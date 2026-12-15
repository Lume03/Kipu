import { createGooglePlayApi, ProviderRejectedError, ProviderUnavailableError } from "./google-play-api.ts";

function assert(value: unknown, message: string): asserts value {
  if (!value) throw new Error(message);
}

async function adapter(details: Record<string, unknown>) {
  const pair = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true, ["sign", "verify"],
  );
  const bytes = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  const privateKey = btoa(String.fromCharCode(...bytes));
  const urls: string[] = [];
  const api = createGooglePlayApi({ get: (name) => name === "GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"
    ? JSON.stringify({ client_email: "test@example.test", private_key: privateKey }) : undefined },
    ((url: string | URL | Request) => {
      urls.push(String(url));
      return Promise.resolve(Response.json(String(url).includes("oauth2")
        ? { access_token: "test-access", expires_in: 3600 } : details));
    }) as typeof fetch);
  return { api, urls };
}

const lifetime = { storeProductId: "lifetime", basePlanId: null, planType: "PRO_LIFETIME" };
const accountId = "expected-account-hash";

Deno.test("productsv2 reads nested state, flat fallback, pending and cancellation without acknowledgement", async () => {
  const cases = [
    { fields: { purchaseStateContext: { purchaseState: "PURCHASED" }, purchaseState: "CANCELLED" }, state: "PURCHASED", lifecycle: "ACTIVE" },
    { fields: { purchaseState: "PURCHASED" }, state: "PURCHASED", lifecycle: "ACTIVE" },
    { fields: { purchaseStateContext: { purchaseState: "PENDING" } }, state: "PENDING", lifecycle: null },
    { fields: { purchaseStateContext: { purchaseState: "CANCELLED" } }, state: "CANCELLED", lifecycle: "REVOKED" },
  ];
  for (const sample of cases) {
    const { api, urls } = await adapter({
      productLineItem: [{ productId: "lifetime" }],
      obfuscatedExternalAccountId: accountId,
      acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      ...sample.fields,
    });
    const result = await api.verifyPurchase(lifetime, "token");
    assert(result.purchaseState === sample.state && result.entitlementState === sample.lifecycle, "v2 state is mapped consistently");
    assert(result.obfuscatedAccountId === accountId, "one-time identity is retained for verification");
    assert(urls[1].includes("/purchases/productsv2/"), "tests exercise the real v2 adapter");
    assert(urls.length === 2, "reading a purchase does not acknowledge it");
  }
});

Deno.test("productsv2 rejects absent or unknown state instead of inferring a purchased entitlement", async () => {
  for (const fields of [{}, { purchaseStateContext: { purchaseState: "UNKNOWN" }, purchaseState: "PURCHASED" }]) {
    const { api } = await adapter({ productLineItem: [{ productId: "lifetime" }], ...fields });
    let rejected = false;
    try { await api.verifyPurchase(lifetime, "token"); }
    catch (error) { rejected = error instanceof ProviderRejectedError; }
    assert(rejected, "unknown provider state is rejected");
  }
});

Deno.test("subscriptions retain the external account identity and canceled paid lifecycle", async () => {
  const { api } = await adapter({
    subscriptionState: "SUBSCRIPTION_STATE_CANCELED",
    externalAccountIdentifiers: { obfuscatedExternalAccountId: accountId },
    lineItems: [{ productId: "monthly", expiryTime: new Date(Date.now() + 86_400_000).toISOString() }],
  });
  const result = await api.verifyPurchase({ storeProductId: "monthly", basePlanId: null, planType: "PRO_MONTHLY" }, "token");
  assert(result.obfuscatedAccountId === accountId, "subscription identity is retained");
  assert(result.purchaseState === "CANCELLED" && result.entitlementState === "CANCELED_ACTIVE", "paid cancellation stays active");
});

Deno.test("Google Play 401 clears cached access token and retries once", async () => {
  const pair = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true, ["sign", "verify"],
  );
  const bytes = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  const privateKey = btoa(String.fromCharCode(...bytes));
  let oauthCalls = 0;
  let apiCalls = 0;
  const authHeaders: string[] = [];
  const api = createGooglePlayApi({ get: (name) => name === "GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"
    ? JSON.stringify({ client_email: "test@example.test", private_key: privateKey }) : undefined },
    ((url: string | URL | Request, init?: RequestInit) => {
      if (String(url).includes("oauth2")) {
        oauthCalls++;
        return Promise.resolve(Response.json({ access_token: `token-${oauthCalls}`, expires_in: 3600 }));
      }
      apiCalls++;
      authHeaders.push(new Headers(init?.headers).get("authorization") ?? "");
      if (apiCalls === 1) {
        return Promise.resolve(new Response("unauthorized", { status: 401 }));
      }
      return Promise.resolve(Response.json({
        productLineItem: [{ productId: "lifetime" }],
        obfuscatedExternalAccountId: accountId,
        purchaseStateContext: { purchaseState: "PURCHASED" },
        acknowledgementState: "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
      }));
    }) as typeof fetch);

  const first = await api.verifyPurchase(lifetime, "token");
  const second = await api.verifyPurchase(lifetime, "token");
  assert(first.purchaseState === "PURCHASED" && second.purchaseState === "PURCHASED", "retry succeeds with refreshed token");
  assert(oauthCalls === 2 && apiCalls === 3, "401 refreshes once and subsequent call reuses new token");
  assert(
    authHeaders[0] === "Bearer token-1" &&
      authHeaders[1] === "Bearer token-2" &&
      authHeaders[2] === "Bearer token-2",
    "retry uses the refreshed token and caches it",
  );
});

Deno.test("persistent Google Play 401 retries only once before throwing ProviderUnavailableError", async () => {
  const pair = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true, ["sign", "verify"],
  );
  const bytes = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  const privateKey = btoa(String.fromCharCode(...bytes));
  let oauthCalls = 0;
  let apiCalls = 0;
  const api = createGooglePlayApi({ get: (name) => name === "GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"
    ? JSON.stringify({ client_email: "test@example.test", private_key: privateKey }) : undefined },
    ((url: string | URL | Request) => {
      if (String(url).includes("oauth2")) {
        oauthCalls++;
        return Promise.resolve(Response.json({ access_token: `token-${oauthCalls}`, expires_in: 3600 }));
      }
      apiCalls++;
      return Promise.resolve(new Response("unauthorized", { status: 401 }));
    }) as typeof fetch);

  let unavailable = false;
  try {
    await api.verifyPurchase(lifetime, "token");
  } catch (error) {
    unavailable = error instanceof ProviderUnavailableError;
  }
  assert(unavailable, "persistent 401 surfaces ProviderUnavailableError");
  assert(oauthCalls === 2 && apiCalls === 2, "401 refreshes and retries exactly once");
});
