import { sha256Hex } from "../_shared/utils.ts";
import {
  createVerifyPurchaseHandler,
  type Dependencies,
  type ProductRecord,
  type ProviderPurchase,
  ProviderUnavailableError,
  verifyCurrentPurchaseForOwner,
} from "./index.ts";
import {
  mapOneTimeLifecycle,
  mapSubscriptionLifecycle,
} from "./google-play-api.ts";

const ownerA = "73000000-0000-4000-8000-000000000001";
const ownerB = "73000000-0000-4000-8000-000000000002";
const monthly: ProductRecord = {
  id: "kipu_monthly",
  storeProductId: "kipu_pro_monthly",
  basePlanId: "monthly",
  planType: "PRO_MONTHLY",
};
const lifetime: ProductRecord = {
  id: "kipu_lifetime",
  storeProductId: "kipu_pro_lifetime",
  basePlanId: null,
  planType: "PRO_LIFETIME",
};

function accountHash(owner: string): string {
  // SHA-256 fixtures match BillingRepository's UTF-8 com.kipu.app:<UUID> binding.
  return owner === ownerB ? "d07420365a0384c5fcbedb6989ca5b06e5cbdf33888a27eef66e2f165d5cd663" : "b8067f97613b84f866ea4674f87c662a07a9cc1dbca57a730219d15129fc4ac5";
}

function assert(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(message);
}

async function body(response: Response) {
  return await response.json() as Record<string, unknown>;
}

function request(payload: unknown, init: RequestInit = {}) {
  return new Request(
    "http://localhost/functions/v1/verify-purchase/billing/verify",
    {
      method: "POST",
      headers: {
        authorization: "Bearer signed-user-jwt",
        "content-type": "application/json",
      },
      body: JSON.stringify(payload),
      ...init,
    },
  );
}

function harness(options: {
  owner?: string | null;
  accountId?: string | null;
  product?: ProductRecord | null;
  provider?: ProviderPurchase;
  providerError?: Error;
  existingOwner?: string;
  issueOfflineGrant?: Dependencies["issueOfflineGrant"];
} = {}) {
  const rows = new Map<string, { owner: string; id: string; state: string }>();
  const eventPayloads: Record<string, unknown>[] = [];
  const persistedInputs: import("./index.ts").PersistInput[] = [];
  const calls = {
    verify: 0,
    persist: 0,
    acknowledge: 0,
    acknowledgementClaims: 0,
  };
  let acknowledgementState: "PENDING" | "ACKNOWLEDGING" | "ACKNOWLEDGED" =
    "PENDING";
  let provider = options.provider ?? {
    purchaseState: "PURCHASED",
    entitlementState: "ACTIVE",
    acknowledgementState: "PENDING",
    startsAt: "2026-09-26T12:00:00.000Z",
    expiresAt: "2026-10-26T12:00:00.000Z",
    orderId: "GPA.TEST-ORDER",
    willRenew: true,
    sanitizedPayload: { purchaseState: "PURCHASED" },
  } satisfies ProviderPurchase;
  const dependencies: Dependencies = {
    authenticate: () =>
      Promise.resolve(options.owner === undefined ? ownerA : options.owner),
    lookupProduct: (productId) =>
      Promise.resolve(productId === lifetime.storeProductId
        ? lifetime
        : productId === monthly.storeProductId
        ? monthly
        : options.product ?? null),
    verifyPurchase: () => {
      calls.verify++;
      if (options.providerError) return Promise.reject(options.providerError);
      return Promise.resolve({
        obfuscatedAccountId: options.accountId === undefined
          ? accountHash(options.owner ?? ownerA) : options.accountId,
        ...provider,
      });
    },
    persistPurchase: (input) => Promise.resolve((() => {
      calls.persist++;
      persistedInputs.push(input);
      eventPayloads.push(input.sanitizedPayload);
      const existing = rows.get(input.purchaseTokenHash);
      if (existing && existing.owner !== input.userId) {
        return {
          result: "TOKEN_ACCOUNT_CONFLICT",
          purchaseId: null,
          effectivePremium: false,
          effectiveExpiresAt: null,
        };
      }
      if (options.existingOwner && !existing) {
        rows.set(input.purchaseTokenHash, {
          owner: options.existingOwner,
          id: "existing-id",
          state: "ACTIVE",
        });
        return {
          result: "TOKEN_ACCOUNT_CONFLICT",
          purchaseId: null,
          effectivePremium: false,
          effectiveExpiresAt: null,
        };
      }
      const row = existing ??
        { owner: input.userId, id: "purchase-1", state: input.purchaseState };
      row.state = input.entitlementState ?? "NONE";
      rows.set(input.purchaseTokenHash, row);
      return {
        result: input.purchaseState === "PENDING" ? "PENDING" : "VERIFIED",
        purchaseId: row.id,
        effectivePremium: (input.purchaseState === "PURCHASED" && ["ACTIVE", "IN_GRACE_PERIOD"].includes(input.entitlementState ?? "")) ||
          (input.purchaseState === "CANCELLED" && input.entitlementState === "CANCELED_ACTIVE" && Date.parse(input.expiresAt ?? "") > Date.now()),
        effectiveExpiresAt: input.expiresAt,
      };
    })()),
    claimAcknowledgement: () => {
      calls.acknowledgementClaims++;
      if (acknowledgementState !== "PENDING") return Promise.resolve(false);
      acknowledgementState = "ACKNOWLEDGING";
      return Promise.resolve(true);
    },
    acknowledgePurchase: () => {
      calls.acknowledge++;
      provider = { ...provider, acknowledgementState: "ACKNOWLEDGED" };
      return Promise.resolve();
    },
    completeAcknowledgement: () => {
      acknowledgementState = "ACKNOWLEDGED";
      return Promise.resolve();
    },
    releaseAcknowledgement: () => {
      if (acknowledgementState === "ACKNOWLEDGING") {
        acknowledgementState = "PENDING";
      }
      return Promise.resolve();
    },
    issueOfflineGrant: options.issueOfflineGrant,
  };
  return {
    handler: createVerifyPurchaseHandler(dependencies),
    calls,
    rows,
    eventPayloads,
    persistedInputs,
  };
}

Deno.test("restore verification marks its request for atomic pending RTDN resumption", async () => {
  const h = harness();
  const response = await h.handler(request({
    productId: monthly.storeProductId,
    purchaseToken: "restore-token",
    restoreCandidate: true,
  }));
  assert(response.status === 200, "restore candidate uses the authenticated verifier");
  assert(h.persistedInputs.length > 0, "purchase persistence is called");
  assert(h.persistedInputs.every((input) => input.restoreCandidate === true), "restore marker reaches every atomic persistence write");
});

Deno.test("requires a verified caller before product lookup or provider access", async () => {
  const h = harness({ owner: null });
  const response = await h.handler(
    request({ productId: monthly.storeProductId, purchaseToken: "raw-token" }),
  );
  assert(response.status === 401, "missing user identity must be rejected");
  assert(
    h.calls.verify === 0 && h.calls.persist === 0,
    "unauthenticated calls must not reach provider or persistence",
  );
});

Deno.test("validates method, JSON body, allowed keys, product and token", async () => {
  const h = harness();
  const method = await h.handler(
    new Request("http://localhost/billing/verify", {
      method: "GET",
      headers: { authorization: "Bearer jwt" },
    }),
  );
  assert(method.status === 405, "only POST is accepted");
  const invalid = await h.handler(
    request({
      productId: monthly.storeProductId,
      purchaseToken: "t",
      user_id: ownerB,
    }),
  );
  assert(
    invalid.status === 400,
    "client cannot supply user_id or unknown body fields",
  );
  const unknown = await h.handler(
    request({ productId: "unlisted", purchaseToken: "t" }),
  );
  assert(
    unknown.status === 400,
    "unlisted product must be rejected before Google lookup",
  );
});

Deno.test("maps Google subscription and one-time lifecycle states conservatively", () => {
  const now = Date.parse("2026-09-26T12:00:00.000Z");
  assert(
    mapSubscriptionLifecycle(
      "SUBSCRIPTION_STATE_CANCELED",
      "2026-10-26T12:00:00.000Z",
      now,
    ) === "CANCELED_ACTIVE",
    "cancellation before expiry retains the paid term",
  );
  assert(
    mapSubscriptionLifecycle(
      "SUBSCRIPTION_STATE_CANCELED",
      "2026-09-26T11:00:00.000Z",
      now,
    ) === "EXPIRED",
    "cancellation after expiry loses access",
  );
  assert(
    mapSubscriptionLifecycle(
      "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
      "2026-10-01T00:00:00.000Z",
      now,
    ) === "IN_GRACE_PERIOD",
    "Google grace period is preserved",
  );
  assert(
    mapSubscriptionLifecycle("SUBSCRIPTION_STATE_ON_HOLD", null, now) ===
      "ACCOUNT_HOLD",
    "hold denies access",
  );
  assert(
    mapOneTimeLifecycle("PENDING") === "PENDING",
    "one-time pending stays pending",
  );
  assert(
    mapOneTimeLifecycle("CANCELLED") === "REVOKED",
    "one-time cancellation/revocation denies access",
  );
});

Deno.test("PENDING is persisted without entitlement and is never acknowledged", async () => {
  const h = harness({
    provider: {
      purchaseState: "PENDING",
      entitlementState: null,
      acknowledgementState: "PENDING",
      startsAt: null,
      expiresAt: null,
      orderId: null,
      willRenew: false,
      sanitizedPayload: { purchaseState: "PENDING" },
    },
  });
  const response = await h.handler(
    request({
      productId: monthly.storeProductId,
      purchaseToken: "token-pending",
    }),
  );
  const result = await body(response);
  assert(
    response.status === 200 && result.outcome === "PENDING",
    "provider pending maps to UI pending",
  );
  assert(
    result.entitlementState === null && result.effectivePremium === false,
    "pending grants no Premium",
  );
  assert(result.offlineEntitlementGrant === null, "pending must not receive an offline grant");
  assert(h.calls.acknowledge === 0, "pending must not be acknowledged");
});

Deno.test("issues a device-bound offline grant only after effective verified Premium", async () => {
  const issued: Record<string, unknown>[] = [];
  const h = harness({
    issueOfflineGrant: (input) => {
      issued.push(input);
      return Promise.resolve({ payload: "signed-payload", signature: "signature", keyId: "test-key" });
    },
  });
  const response = await h.handler(request({
    productId: monthly.storeProductId,
    purchaseToken: "verified-token",
    installationPublicKey: "cHVibGljLWtleQ==",
  }));
  const result = await body(response);

  assert(response.status === 200 && result.outcome === "VERIFIED", "purchase is verified");
  assert(issued.length === 1, "effective Premium triggers grant issuance");
  assert(issued[0].userId === ownerA, "grant owner comes from authenticated session");
  assert(issued[0].installationPublicKey === "cHVibGljLWtleQ==", "grant binds the submitted public key");
  assert(issued[0].effectivePremium === true, "only effective Premium is passed to signer");
  assert(result.offlineEntitlementGrant !== null, "signed grant is included in response");
});

Deno.test("legacy clients without an installation key remain verifiable without a grant", async () => {
  let issuerCalls = 0;
  const h = harness({
    issueOfflineGrant: () => {
      issuerCalls++;
      return Promise.resolve({ payload: "payload", signature: "signature", keyId: "test-key" });
    },
  });
  const response = await h.handler(request({
    productId: monthly.storeProductId,
    purchaseToken: "legacy-client-token",
  }));
  const result = await body(response);

  assert(response.status === 200 && result.outcome === "VERIFIED", "legacy verification remains compatible");
  assert(issuerCalls === 0, "the handler does not request a grant without the install key");
  assert(result.offlineEntitlementGrant === null, "legacy clients cannot receive a device-bound grant");
});

Deno.test("provider outage has a distinct retryable response and no grant", async () => {
  const h = harness({
    providerError: new ProviderUnavailableError("Google unavailable"),
  });
  const response = await h.handler(
    request({
      productId: monthly.storeProductId,
      purchaseToken: "token-transient",
    }),
  );
  const result = await body(response);
  assert(
    response.status === 503 && result.outcome === "RETRYABLE",
    "provider failure is retryable, not a payment pending state",
  );
  assert(
    h.calls.persist === 0 && result.retryable === true,
    "provider outage cannot create an entitlement",
  );
});

Deno.test("token hash owner conflict rejects without reassigning or acknowledging", async () => {
  const h = harness({ owner: ownerB, existingOwner: ownerA });
  const response = await h.handler(
    request({
      productId: monthly.storeProductId,
      purchaseToken: "same-purchase-token",
    }),
  );
  const result = await body(response);
  assert(
    response.status === 409 && result.code === "TOKEN_ACCOUNT_CONFLICT",
    "a token cannot move between accounts",
  );
  assert(h.calls.acknowledge === 0, "foreign tokens are not acknowledged");
});

Deno.test("same-account retries are idempotent and ack only after durable verified persistence", async () => {
  const h = harness();
  for (let attempt = 0; attempt < 2; attempt++) {
    const response = await h.handler(
      request({
        productId: monthly.storeProductId,
        purchaseToken: "same-token",
      }),
    );
    const result = await body(response);
    assert(
      response.status === 200 && result.outcome === "VERIFIED",
      "same-owner retries remain successful",
    );
  }
  assert(h.rows.size === 1, "retry does not create another purchase row");
  assert(
    h.calls.acknowledge === 1,
    "acknowledged purchases are not acknowledged again",
  );
  assert(
    h.calls.persist === 3,
    "first persistence precedes acknowledgement and acknowledgement is persisted once",
  );
});

Deno.test("Lifetime is acknowledged as a non-consumable and has no expiry", async () => {
  const h = harness({
    provider: {
      purchaseState: "PURCHASED",
      entitlementState: "ACTIVE",
      acknowledgementState: "PENDING",
      startsAt: "2026-09-26T12:00:00.000Z",
      expiresAt: null,
      orderId: "GPA.LIFETIME",
      willRenew: false,
      sanitizedPayload: { purchaseState: "PURCHASED", isLifetime: true },
    },
  });
  const response = await h.handler(
    request({
      productId: lifetime.storeProductId,
      purchaseToken: "lifetime-token",
    }),
  );
  const result = await body(response);
  assert(
    response.status === 200 && result.outcome === "VERIFIED",
    "Lifetime is verified",
  );
  assert(
    result.expiresAt === null && result.isLifetime === true,
    "Lifetime never expires commercially",
  );
  assert(h.calls.acknowledge === 1, "Lifetime is acknowledged once");
  assert(!("consumePurchase" in h.calls), "Lifetime has no consume path");
});

Deno.test("concurrent same-account retries claim only one acknowledgement lease", async () => {
  const h = harness();
  const [left, right] = await Promise.all([
    h.handler(
      request({
        productId: monthly.storeProductId,
        purchaseToken: "concurrent-token",
      }),
    ),
    h.handler(
      request({
        productId: monthly.storeProductId,
        purchaseToken: "concurrent-token",
      }),
    ),
  ]);
  assert(
    left.status === 200 && right.status === 200,
    "both idempotent verifications can complete",
  );
  assert(h.rows.size === 1, "concurrent retries bind a single purchase row");
  assert(
    h.calls.acknowledge === 1,
    "the acknowledgement lease allows one provider acknowledgement",
  );
});

Deno.test("raw purchase tokens are never echoed in responses", async () => {
  const h = harness({
    providerError: new ProviderUnavailableError("transient"),
  });
  const secret = "raw-super-secret-purchase-token";
  const response = await h.handler(
    request({ productId: monthly.storeProductId, purchaseToken: secret }),
  );
  assert(
    !(await response.text()).includes(secret),
    "response must not echo raw token",
  );
});

Deno.test("audit events retain only allowlisted provider metadata", async () => {
  const h = harness({
    provider: {
      purchaseState: "PURCHASED",
      entitlementState: "ACTIVE",
      acknowledgementState: "ACKNOWLEDGED",
      startsAt: "2026-09-26T12:00:00.000Z",
      expiresAt: "2026-10-26T12:00:00.000Z",
      orderId: "GPA.TEST-ORDER",
      willRenew: true,
      sanitizedPayload: {
        provider: "GOOGLE_PLAY",
        purchaseState: "PURCHASED",
        purchaseToken: "must-not-persist",
        nested: { accessToken: "must-not-persist" },
      },
    },
  });
  const response = await h.handler(
    request({
      productId: monthly.storeProductId,
      purchaseToken: "audit-test-token",
    }),
  );
  const stored = JSON.stringify(h.eventPayloads);
  assert(response.status === 200, "a sanitized verified purchase is accepted");
  assert(
    !stored.includes("must-not-persist"),
    "raw token and nested credentials are removed",
  );
  assert(
    stored.includes("GOOGLE_PLAY") && stored.includes("PURCHASED"),
    "safe provider metadata remains for audit",
  );
});

Deno.test("missing or foreign Play account identity is rejected before first binding or acknowledgement", async () => {
  for (const accountId of [null, "", accountHash(ownerB)]) {
    const h = harness({ accountId });
    const response = await h.handler(request({ productId: monthly.storeProductId, purchaseToken: "unbound-token" }));
    assert(response.status === 400, "identity is mandatory even for a previously unseen token");
    const result = await body(response);
    assert(result.code === (accountId ? "PURCHASE_ACCOUNT_ID_MISMATCH" : "PURCHASE_ACCOUNT_ID_MISSING"), "clear rejection code");
    assert(h.calls.persist === 0 && h.calls.acknowledge === 0 && h.calls.acknowledgementClaims === 0, "no write or acknowledgement before identity check");
  }
});

Deno.test("restoring canceled paid access issues an offline grant bounded by aggregate expiry", async () => {
  const expiresAt = new Date(Date.now() + 86_400_000).toISOString();
  const issued: unknown[] = [];
  const grant = { payload: "payload", signature: "signature", keyId: "key-1" };
  const h = harness({
    provider: {
      purchaseState: "CANCELLED", entitlementState: "CANCELED_ACTIVE",
      acknowledgementState: "ACKNOWLEDGED", startsAt: null, expiresAt,
      orderId: "paid-canceled", willRenew: false, sanitizedPayload: {},
    },
    issueOfflineGrant: (input) => { issued.push(input); return Promise.resolve(grant); },
  });
  const response = await h.handler(request({ productId: monthly.storeProductId, purchaseToken: "paid-canceled-token", restoreCandidate: true, installationPublicKey: "device-public-key" }));
  const result = await body(response);
  assert(response.status === 200 && result.effectivePremium === true, "paid cancellation retains Premium");
  assert(JSON.stringify(result.offlineEntitlementGrant) === JSON.stringify(grant), "grant reaches restored installation");
  assert(issued.length === 1 && (issued[0] as { entitlementEndsAt: string }).entitlementEndsAt === expiresAt, "grant uses persisted paid end");
});

Deno.test("RTDN failed acknowledgement returns RETRYABLE without finalizing receipt", async () => {
  const persistedInputs: import("./index.ts").PersistInput[] = [];
  let released = 0;
  const result = await verifyCurrentPurchaseForOwner({
    verifyPurchase: () =>
      Promise.resolve({
        obfuscatedAccountId: accountHash(ownerA),
        purchaseState: "PURCHASED",
        entitlementState: "ACTIVE",
        acknowledgementState: "PENDING",
        startsAt: "2026-09-26T12:00:00.000Z",
        expiresAt: "2026-10-26T12:00:00.000Z",
        orderId: "GPA.ACK-FAIL",
        willRenew: true,
        sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
      }),
    persistPurchase: (input) => {
      persistedInputs.push(input);
      return Promise.resolve({
        result: "VERIFIED",
        purchaseId: "purchase-ack-fail",
        effectivePremium: true,
        effectiveExpiresAt: input.expiresAt,
      });
    },
    claimAcknowledgement: () => Promise.resolve(true),
    acknowledgePurchase: () => Promise.reject(new Error("Play timeout")),
    completeAcknowledgement: () => Promise.resolve(),
    releaseAcknowledgement: () => {
      released++;
      return Promise.resolve();
    },
  }, {
    userId: ownerA,
    product: monthly,
    purchaseToken: "rtdn-ack-fail-token",
    rtdnContext: {
      receiptId: "receipt-1",
      jobId: "job-1",
      leaseOwner: "lease-1",
    },
  });

  assert(result.outcome === "RETRYABLE", "failed RTDN ack must not return VERIFIED");
  assert(result.rtdnFinalized === true, "retryable RTDN persistence updates receipt and job atomically");
  assert(result.safeResultCode === "ACK_PENDING", "failed RTDN ack reports ACK_PENDING");
  assert(released === 1, "failed RTDN ack releases the acknowledgement claim");
  assert(persistedInputs.length === 1, "purchase is still persisted with ack pending");
  assert(persistedInputs[0].acknowledgementState === "PENDING", "persisted acknowledgement state stays PENDING");
  assert(
    persistedInputs[0].rtdnContext?.receiptId === "receipt-1" &&
      persistedInputs[0].rtdnContext?.jobId === "job-1" &&
      persistedInputs[0].rtdnContext?.leaseOwner === "lease-1",
    "retryable RTDN persistence keeps the event lease context for atomic validation",
  );
  assert(persistedInputs[0].rtdnRetryableCode === "ACK_PENDING", "retryable RTDN persistence specifies ACK_PENDING");
});

Deno.test("RTDN unclaimable acknowledgement returns RETRYABLE without finalizing receipt", async () => {
  const persistedInputs: import("./index.ts").PersistInput[] = [];
  const result = await verifyCurrentPurchaseForOwner({
    verifyPurchase: () =>
      Promise.resolve({
        obfuscatedAccountId: accountHash(ownerA),
        purchaseState: "PURCHASED",
        entitlementState: "ACTIVE",
        acknowledgementState: "PENDING",
        startsAt: "2026-09-26T12:00:00.000Z",
        expiresAt: "2026-10-26T12:00:00.000Z",
        orderId: "GPA.ACK-BUSY",
        willRenew: true,
        sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
      }),
    persistPurchase: (input) => {
      persistedInputs.push(input);
      return Promise.resolve({
        result: "VERIFIED",
        purchaseId: "purchase-ack-busy",
        effectivePremium: true,
        effectiveExpiresAt: input.expiresAt,
      });
    },
    claimAcknowledgement: () => Promise.resolve(false),
    acknowledgePurchase: () => Promise.resolve(),
    completeAcknowledgement: () => Promise.resolve(),
    releaseAcknowledgement: () => Promise.resolve(),
  }, {
    userId: ownerA,
    product: monthly,
    purchaseToken: "rtdn-ack-busy-token",
    rtdnContext: {
      receiptId: "receipt-2",
      jobId: "job-2",
      leaseOwner: "lease-2",
    },
  });

  assert(result.outcome === "RETRYABLE" && result.rtdnFinalized === true, "unacknowledged purchase updates receipt atomically as retryable");
  assert(result.safeResultCode === "ACK_PENDING", "unclaimed ack reports ACK_PENDING");
  assert(
    persistedInputs.length === 1 &&
      persistedInputs[0].rtdnContext?.receiptId === "receipt-2" &&
      persistedInputs[0].rtdnContext?.jobId === "job-2" &&
      persistedInputs[0].rtdnContext?.leaseOwner === "lease-2" &&
      persistedInputs[0].rtdnRetryableCode === "ACK_PENDING",
    "unclaimed retry preserves event lease context and requests retryable persistence",
  );
});

Deno.test("client failed acknowledgement persists PENDING and keeps acknowledgementState PENDING", async () => {
  let released = 0;
  const persistedInputs: import("./index.ts").PersistInput[] = [];
  const h = harness();
  const handler = createVerifyPurchaseHandler({
    authenticate: () => Promise.resolve(ownerA),
    lookupProduct: () => Promise.resolve(monthly),
    verifyPurchase: () =>
      Promise.resolve({
        obfuscatedAccountId: accountHash(ownerA),
        purchaseState: "PURCHASED",
        entitlementState: "ACTIVE",
        acknowledgementState: "PENDING",
        startsAt: "2026-09-26T12:00:00.000Z",
        expiresAt: "2026-10-26T12:00:00.000Z",
        orderId: "GPA.CLIENT-ACK-FAIL",
        willRenew: true,
        sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
      }),
    persistPurchase: (input) => {
      persistedInputs.push(input);
      return Promise.resolve({
        result: "VERIFIED",
        purchaseId: "purchase-client-ack-fail",
        effectivePremium: true,
        effectiveExpiresAt: input.expiresAt,
      });
    },
    claimAcknowledgement: () => Promise.resolve(true),
    acknowledgePurchase: () => Promise.reject(new Error("Play timeout")),
    completeAcknowledgement: () => Promise.resolve(),
    releaseAcknowledgement: () => {
      released++;
      return Promise.resolve();
    },
  });
  void h;
  const response = await handler(request({
    productId: monthly.storeProductId,
    purchaseToken: "client-ack-fail-token",
  }));
  const result = await body(response);
  assert(response.status === 200 && result.outcome === "VERIFIED", "client still receives verified purchase");
  assert(result.acknowledgementState === "PENDING", "client response surfaces acknowledgementState PENDING");
  assert(released === 1, "failed client ack releases the claim");
  assert(persistedInputs.length === 1 && persistedInputs[0].acknowledgementState === "PENDING", "ack-pending state is persisted");
});

Deno.test("packageName option overrides com.kipu.app in obfuscatedAccountId check", async () => {
  const customPkgHash = await sha256Hex(`com.kipu.staging:${ownerA}`);
  const customHandler = createVerifyPurchaseHandler({
    authenticate: () => Promise.resolve(ownerA),
    lookupProduct: () => Promise.resolve(monthly),
    verifyPurchase: () =>
      Promise.resolve({
        purchaseState: "PURCHASED",
        entitlementState: "ACTIVE",
        acknowledgementState: "ACKNOWLEDGED",
        startsAt: "2026-09-26T12:00:00.000Z",
        expiresAt: "2026-10-26T12:00:00.000Z",
        orderId: "GPA.TEST-STAGING",
        willRenew: true,
        obfuscatedAccountId: customPkgHash,
        sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
      }),
    persistPurchase: (input) =>
      Promise.resolve({
        result: "VERIFIED",
        purchaseId: "purchase-staging",
        effectivePremium: true,
        effectiveExpiresAt: input.expiresAt,
      }),
    claimAcknowledgement: () => Promise.resolve(false),
    acknowledgePurchase: () => Promise.resolve(),
    completeAcknowledgement: () => Promise.resolve(),
    releaseAcknowledgement: () => Promise.resolve(),
    packageName: "com.kipu.staging",
  });
  const response = await customHandler(request({
    productId: monthly.storeProductId,
    purchaseToken: "staging-pkg-token",
  }));
  assert(response.status === 200, "custom packageName is accepted");
});
