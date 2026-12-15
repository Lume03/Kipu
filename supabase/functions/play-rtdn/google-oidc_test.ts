import { verifyPubSubOidcToken } from "./google-oidc.ts";

function assert(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(message);
}

function base64Url(value: Uint8Array | string) {
  const bytes = typeof value === "string" ? new TextEncoder().encode(value) : value;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

async function fixture() {
  const pair = await crypto.subtle.generateKey({
    name: "RSASSA-PKCS1-v1_5",
    modulusLength: 2048,
    publicExponent: new Uint8Array([1, 0, 1]),
    hash: "SHA-256",
  }, true, ["sign", "verify"]);
  const exported = await crypto.subtle.exportKey("jwk", pair.publicKey);
  const jwk = { ...exported, kid: "rtdn-test-key", alg: "RS256", use: "sig" };
  const fetchImpl: typeof fetch = () =>
    Promise.resolve(
      new Response(JSON.stringify({ keys: [jwk] }), {
        status: 200,
        headers: { "content-type": "application/json", "cache-control": "public, max-age=3600" },
      }),
    );
  const nowSeconds = 1_791_450_000;
  async function token(claims: Record<string, unknown> = {}, tamper = false) {
    const header = base64Url(JSON.stringify({ alg: "RS256", kid: "rtdn-test-key", typ: "JWT" }));
    const payload = base64Url(JSON.stringify({
      iss: "https://accounts.google.com",
      aud: "https://kipu.example/rtdn",
      email: "billing-push@kipu.iam.gserviceaccount.com",
      email_verified: true,
      exp: nowSeconds + 300,
      iat: nowSeconds,
      ...claims,
    }));
    const unsigned = `${header}.${payload}`;
    const signature = new Uint8Array(await crypto.subtle.sign(
      "RSASSA-PKCS1-v1_5",
      pair.privateKey,
      new TextEncoder().encode(unsigned),
    ));
    if (tamper) signature[0] ^= 1;
    return `${unsigned}.${base64Url(signature)}`;
  }
  return { fetchImpl, nowSeconds, token };
}

Deno.test("accepts a signed Pub/Sub token only for the configured audience and service account", async () => {
  const f = await fixture();
  const token = await f.token();
  const valid = await verifyPubSubOidcToken(token, {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl: f.fetchImpl,
    nowSeconds: f.nowSeconds,
  });
  const wrongAudience = await verifyPubSubOidcToken(await f.token({ aud: "https://attacker.example" }), {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl: f.fetchImpl,
    nowSeconds: f.nowSeconds,
  });
  const wrongEmail = await verifyPubSubOidcToken(await f.token({ email: "other@kipu.iam.gserviceaccount.com" }), {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl: f.fetchImpl,
    nowSeconds: f.nowSeconds,
  });
  assert(valid, "valid Google OIDC token should pass");
  assert(!wrongAudience && !wrongEmail, "audience or caller mismatch must fail");
});

Deno.test("rejects bad signatures, unsupported issuers, unverified email and expired tokens", async () => {
  const f = await fixture();
  const options = {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl: f.fetchImpl,
    nowSeconds: f.nowSeconds,
  };
  const badSignature = await verifyPubSubOidcToken(await f.token({}, true), options);
  const wrongIssuer = await verifyPubSubOidcToken(await f.token({ iss: "https://attacker.example" }), options);
  const unverifiedEmail = await verifyPubSubOidcToken(await f.token({ email_verified: false }), options);
  const expired = await verifyPubSubOidcToken(await f.token({ exp: f.nowSeconds }), options);
  const futureIssued = await verifyPubSubOidcToken(await f.token({ iat: f.nowSeconds + 120 }), options);
  assert(!badSignature, "invalid JWT signature must fail");
  assert(!wrongIssuer && !unverifiedEmail && !expired && !futureIssued, "claims outside policy must fail");
});

Deno.test("fails closed when the Google signing key endpoint is unavailable", async () => {
  const f = await fixture();
  const token = await f.token();
  const result = await verifyPubSubOidcToken(token, {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl: () => Promise.resolve(new Response("unavailable", { status: 503 })),
    nowSeconds: f.nowSeconds,
  });
  assert(!result, "key fetch failure must reject identity");
});

Deno.test("refreshes JWKS once on rotated kid after cooldown without evicting cache on unknown kids", async () => {
  const makeKey = async (kid: string) => {
    const pair = await crypto.subtle.generateKey({
      name: "RSASSA-PKCS1-v1_5",
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: "SHA-256",
    }, true, ["sign", "verify"]);
    const exported = await crypto.subtle.exportKey("jwk", pair.publicKey);
    return {
      jwk: { ...exported, kid, alg: "RS256", use: "sig" },
      sign: async (claims: Record<string, unknown>) => {
        const header = base64Url(JSON.stringify({ alg: "RS256", kid, typ: "JWT" }));
        const payload = base64Url(JSON.stringify({
          iss: "https://accounts.google.com",
          aud: "https://kipu.example/rtdn",
          email: "billing-push@kipu.iam.gserviceaccount.com",
          email_verified: true,
          ...claims,
        }));
        const unsigned = `${header}.${payload}`;
        const sig = new Uint8Array(await crypto.subtle.sign(
          "RSASSA-PKCS1-v1_5",
          pair.privateKey,
          new TextEncoder().encode(unsigned),
        ));
        return `${unsigned}.${base64Url(sig)}`;
      },
    };
  };

  const oldKey = await makeKey("kid-old");
  const newKey = await makeKey("kid-new");
  const attackerKey = await makeKey("kid-forged");
  let activeKeys = [oldKey.jwk];
  const state = { fetchCount: 0, failNextFetch: false };
  const fetchCount = () => state.fetchCount;
  const fetchImpl: typeof fetch = () => {
    state.fetchCount++;
    if (state.failNextFetch) {
      state.failNextFetch = false;
      return Promise.resolve(new Response("down", { status: 503 }));
    }
    return Promise.resolve(
      new Response(JSON.stringify({ keys: activeKeys }), {
        status: 200,
        headers: { "content-type": "application/json", "cache-control": "public, max-age=3600" },
      }),
    );
  };
  const baseTime = 1_791_450_000;
  const baseOpts = {
    audience: "https://kipu.example/rtdn",
    serviceAccount: "billing-push@kipu.iam.gserviceaccount.com",
    fetchImpl,
  };
  const claimsAt = (t: number) => ({ iat: t, exp: t + 300 });

  // Warm cache with oldKey.
  assert(
    await verifyPubSubOidcToken(await oldKey.sign(claimsAt(baseTime)), { ...baseOpts, nowSeconds: baseTime }),
    "initial token with old key verifies",
  );
  assert(fetchCount() === 1, "initial verification fetches JWKS once");

  // Forged unknown-kid burst within cooldown must NOT refetch or evict cache.
  for (let i = 0; i < 5; i++) {
    assert(
      !await verifyPubSubOidcToken(await attackerKey.sign(claimsAt(baseTime + 10)), { ...baseOpts, nowSeconds: baseTime + 10 }),
      "forged unknown kid fails",
    );
  }
  assert(fetchCount() === 1, "unknown kid within cooldown must not trigger JWKS fetch");
  assert(
    await verifyPubSubOidcToken(await oldKey.sign(claimsAt(baseTime + 11)), { ...baseOpts, nowSeconds: baseTime + 11 }),
    "valid cached key must remain usable after unknown kid attempts",
  );
  assert(fetchCount() === 1, "valid cached key must not be evicted by forged tokens");

  // Failed refresh after cooldown must keep existing cached keys intact and respect cooldown.
  state.failNextFetch = true;
  assert(
    !await verifyPubSubOidcToken(await attackerKey.sign(claimsAt(baseTime + 65)), { ...baseOpts, nowSeconds: baseTime + 65 }),
    "failed refresh rejects unknown kid",
  );
  assert(fetchCount() === 2, "refresh attempted once after cooldown");
  assert(
    await verifyPubSubOidcToken(await oldKey.sign(claimsAt(baseTime + 66)), { ...baseOpts, nowSeconds: baseTime + 66 }),
    "valid cached key remains usable after failed refresh",
  );
  assert(fetchCount() === 2, "failed refresh must not evict cached keys");

  // Genuine key rotation after cooldown refreshes once and accepts immediately on first push.
  activeKeys = [newKey.jwk];
  assert(
    !await verifyPubSubOidcToken(await newKey.sign(claimsAt(baseTime + 70)), { ...baseOpts, nowSeconds: baseTime + 70 }),
    "rotation inside cooldown waits until cooldown elapses",
  );
  assert(fetchCount() === 2, "cooldown prevents amplification after failed attempt");
  assert(
    await verifyPubSubOidcToken(await newKey.sign(claimsAt(baseTime + 126)), { ...baseOpts, nowSeconds: baseTime + 126 }),
    "first push with rotated kid after cooldown refreshes and succeeds",
  );
  assert(fetchCount() === 3, "rotation triggers exactly one JWKS refresh");
});
