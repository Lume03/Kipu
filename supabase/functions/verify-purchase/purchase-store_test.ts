import { createPurchaseStore, PersistenceUnavailableError } from "./purchase-store.ts";

function assert(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(message);
}

Deno.test("service role cannot substitute for the auth/catalog API key", () => {
  let rejected = false;
  try {
    createPurchaseStore({
      get: (name) =>
        ({
          SUPABASE_URL: "https://kipu.test",
          SUPABASE_SERVICE_ROLE_KEY: "server-only-service-key",
        } as Record<string, string>)[name],
    });
  } catch {
    rejected = true;
  }
  assert(rejected, "missing public API key must fail closed");
});

Deno.test("caller credentials stay on auth/catalog reads and server key stays on RPC writes", async () => {
  const requests: Array<{ url: string; headers: Headers; body: string }> = [];
  const json = (data: unknown) => Promise.resolve(Response.json(data));
  const fakeFetch: typeof fetch = (input, init = {}) => {
    const headers = new Headers(init.headers);
    const body = typeof init.body === "string" ? init.body : "";
    const url = String(input);
    requests.push({ url, headers, body });
    if (url.endsWith("/auth/v1/user")) {
      return json({ id: "73000000-0000-4000-8000-000000000001" });
    }
    if (url.includes("/rest/v1/billing_products?")) {
      return json([{
        id: "kipu_monthly",
        store_product_id: "kipu_pro_monthly",
        base_plan_id: "monthly",
        plan_type: "PRO_MONTHLY",
      }]);
    }
    if (url.endsWith("/persist_verified_billing_purchase")) {
      return json([{
        result: "VERIFIED",
        purchase_id: "purchase-id",
        effective_premium: true,
        effective_expires_at: "2026-10-26T12:00:00.000Z",
      }]);
    }
    if (url.endsWith("/persist_verified_restored_billing_purchase")) {
      return json([{
        result: "VERIFIED",
        purchase_id: "purchase-id",
        effective_premium: true,
        effective_expires_at: "2026-10-26T12:00:00.000Z",
      }]);
    }
    if (url.endsWith("/claim_billing_purchase_acknowledgement")) {
      return json(true);
    }
    return json(true);
  };
  const store = createPurchaseStore({
    get: (name) =>
      ({
        SUPABASE_URL: "https://kipu.test",
        SUPABASE_ANON_KEY: "public-anon-key",
        SUPABASE_SERVICE_ROLE_KEY: "server-only-service-key",
      } as Record<string, string>)[name],
  }, fakeFetch);
  const callerRequest = new Request(
    "https://kipu.test/functions/v1/verify-purchase/billing/verify",
    {
      headers: { authorization: "Bearer user-jwt" },
    },
  );
  const userId = await store.authenticate(callerRequest);
  const product = await store.lookupProduct(
    "kipu_pro_monthly",
    "Bearer user-jwt",
  );
  const persisted = await store.persistPurchase({
    userId: userId!,
    storeProductId: "kipu_pro_monthly",
    purchaseTokenHash: "a".repeat(64),
    orderId: null,
    purchaseState: "PURCHASED",
    entitlementState: "ACTIVE",
    acknowledgementState: "PENDING",
    startsAt: "2026-09-26T12:00:00.000Z",
    expiresAt: "2026-10-26T12:00:00.000Z",
    sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
  });
  const restored = await store.persistPurchase({
    userId: userId!,
    storeProductId: "kipu_pro_monthly",
    purchaseTokenHash: "b".repeat(64),
    orderId: null,
    purchaseState: "PURCHASED",
    entitlementState: "ACTIVE",
    acknowledgementState: "PENDING",
    startsAt: "2026-09-26T12:00:00.000Z",
    expiresAt: "2026-10-26T12:00:00.000Z",
    sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
    restoreCandidate: true,
  });

  assert(
    userId === "73000000-0000-4000-8000-000000000001",
    "auth owner comes from the verified Supabase user response",
  );
  assert(
    product?.storeProductId === "kipu_pro_monthly",
    "catalog data is resolved using the caller JWT",
  );
  assert(
    persisted.effectivePremium && persisted.effectiveExpiresAt !== null,
    "server writer result is returned to the handler",
  );
  assert(restored.effectivePremium, "restored purchase uses the restore writer result");
  const userReads = requests.filter((request) =>
    request.url.includes("/auth/v1/user") ||
    request.url.includes("/billing_products?")
  );
  assert(
    userReads.every((request) =>
      request.headers.get("authorization") === "Bearer user-jwt"
    ),
    "user-facing reads use only the user's JWT",
  );
  assert(
    userReads.every((request) =>
      request.headers.get("apikey") === "public-anon-key"
    ),
    "client-safe API key is used for auth/catalog reads",
  );
  const rpc = requests.find((request) =>
    request.url.endsWith("/persist_verified_billing_purchase")
  );
  const restoreRpc = requests.find((request) =>
    request.url.endsWith("/persist_verified_restored_billing_purchase")
  );
  assert(
    rpc?.headers.get("authorization") === "Bearer server-only-service-key",
    "only server RPCs use the service role credential",
  );
  assert(
    !rpc?.body.includes("purchaseToken"),
    "RPC persists no raw provider token",
  );
  assert(
    restoreRpc?.headers.get("authorization") === "Bearer server-only-service-key",
    "restore reconciliation uses only the server RPC credential",
  );
  assert(!restoreRpc?.body.includes("purchaseToken"), "restore RPC receives only the token hash");
  assert(
    !requests.some((request) =>
      request.headers.get("authorization") ===
        "Bearer server-only-service-key" &&
      request.url.includes("/auth/v1/user")
    ),
    "service secret never verifies caller identity",
  );
});

Deno.test("persistPurchase rejects unknown RPC result instead of coercing to VERIFIED", async () => {
  for (const badResult of ["UNKNOWN_STATUS", null, undefined, 42]) {
    const store = createPurchaseStore({
      get: (name) =>
        ({
          SUPABASE_URL: "https://kipu.test",
          SUPABASE_ANON_KEY: "public-anon-key",
          SUPABASE_SERVICE_ROLE_KEY: "server-only-service-key",
        } as Record<string, string>)[name],
    }, () =>
      Promise.resolve(Response.json([{
        result: badResult,
        purchase_id: "purchase-id",
        effective_premium: true,
        effective_expires_at: "2026-10-26T12:00:00.000Z",
      }])));

    let threwPersistenceError = false;
    try {
      await store.persistPurchase({
        userId: "73000000-0000-4000-8000-000000000001",
        storeProductId: "kipu_pro_monthly",
        purchaseTokenHash: "c".repeat(64),
        orderId: null,
        purchaseState: "PURCHASED",
        entitlementState: "ACTIVE",
        acknowledgementState: "PENDING",
        startsAt: "2026-09-26T12:00:00.000Z",
        expiresAt: "2026-10-26T12:00:00.000Z",
        sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
      });
    } catch (error) {
      threwPersistenceError = error instanceof PersistenceUnavailableError;
    }
    assert(threwPersistenceError, `unknown result ${String(badResult)} must fail closed`);
  }
});

Deno.test("retryable RTDN persistence calls lease-validated RPC with safe result code", async () => {
  const requests: Array<{ url: string; body: Record<string, unknown> }> = [];
  const store = createPurchaseStore({
    get: (name) =>
      ({
        SUPABASE_URL: "https://kipu.test",
        SUPABASE_ANON_KEY: "public-anon-key",
        SUPABASE_SERVICE_ROLE_KEY: "server-only-service-key",
      } as Record<string, string>)[name],
  }, (input, init = {}) => {
    requests.push({
      url: String(input),
      body: JSON.parse(String(init.body)),
    });
    return Promise.resolve(Response.json([{
      result: "VERIFIED",
      purchase_id: "purchase-retry",
      effective_premium: true,
      effective_expires_at: "2026-10-26T12:00:00.000Z",
    }]));
  });

  const result = await store.persistPurchase({
    userId: "73000000-0000-4000-8000-000000000001",
    storeProductId: "kipu_pro_monthly",
    purchaseTokenHash: "d".repeat(64),
    orderId: "GPA.RETRY",
    purchaseState: "PURCHASED",
    entitlementState: "ACTIVE",
    acknowledgementState: "PENDING",
    startsAt: "2026-09-26T12:00:00.000Z",
    expiresAt: "2026-10-26T12:00:00.000Z",
    sanitizedPayload: { provider: "GOOGLE_PLAY", purchaseState: "PURCHASED" },
    rtdnContext: {
      receiptId: "receipt-retry",
      jobId: "job-retry",
      leaseOwner: "lease-retry",
    },
    rtdnRetryableCode: "ACK_PENDING",
  });

  assert(result.result === "VERIFIED", "retryable RTDN persistence parses writer result");
  assert(requests.length === 1, "one RPC call is made");
  assert(
    requests[0].url.endsWith("/rest/v1/rpc/persist_retryable_rtdn_billing_purchase"),
    "retryable RTDN uses the lease-validated RPC",
  );
  assert(
    requests[0].body.p_receipt_id === "receipt-retry" &&
      requests[0].body.p_job_id === "job-retry" &&
      requests[0].body.p_lease_owner === "lease-retry" &&
      requests[0].body.p_safe_result_code === "ACK_PENDING" &&
      requests[0].body.p_acknowledgement_state === "PENDING",
    "RPC receives lease context, PENDING acknowledgement state, and safe result code",
  );
});
