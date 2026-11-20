// Test doubles implement asynchronous dependency interfaces.
// deno-lint-ignore-file require-await
import { createAuthAccessHandler, Dependencies } from "./index.ts";

function assertEquals(actual: unknown, expected: unknown, message = "values differ") {
  const left = JSON.stringify(actual);
  const right = JSON.stringify(expected);
  if (left !== right) {
    throw new Error(`${message}: expected ${right}, got ${left}`);
  }
}

const defaultDeps: Dependencies = {
  consumeRateBucket: async () => ({ allowed: true, retryAfterSeconds: 0 }),
  checkEmailExists: async () => false,
  signUpWithAuth: async () => ({}),
  signInWithAuth: async () => ({}),
  resetPasswordForEmail: async () => ({}),
  beginRecoverySend: async () => ({
    rate: { allowed: true, retry_after_seconds: 0 },
    slot: { allowed: true, retry_after_seconds: 0 },
  }),
  markOtpSent: async () => {},
};

Deno.test("recovery - returns 202 for both existing and non-existing email per SC-002", async () => {
  const handler = createAuthAccessHandler({
    ...defaultDeps,
    resetPasswordForEmail: async (email) => email === "existing@example.com"
      ? { error: { message: "SMTP error", status: 500 } } : {},
  });

  // Existing email
  const reqExisting = new Request("https://example.supabase.co/functions/v1/auth-access/recovery", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ email: "existing@example.com" }),
  });
  const resExisting = await handler(reqExisting);
  assertEquals(resExisting.status, 202);
  const dataExisting = await resExisting.json();
  assertEquals(dataExisting.status, "ACCEPTED");

  // Non-existing email
  const reqNonExisting = new Request("https://example.supabase.co/functions/v1/auth-access/recovery", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ email: "nonexisting@example.com" }),
  });
  const resNonExisting = await handler(reqNonExisting);
  assertEquals(resNonExisting.status, 202);
  const dataNonExisting = await resNonExisting.json();
  assertEquals(dataNonExisting.status, "ACCEPTED");
});

Deno.test("recovery resend uses the recovery guard and returns its cooldown", async () => {
  const handler = createAuthAccessHandler({
    ...defaultDeps,
    beginRecoverySend: async (_ip, guardKey) => {
      assertEquals(guardKey, "recovery:user@example.com");
      return {
        rate: { allowed: true, retry_after_seconds: 0 },
        slot: { allowed: false, retry_after_seconds: 47, reason: "cooldown" },
      };
    },
    resetPasswordForEmail: async () => { throw new Error("No email should be sent"); },
  });
  const res = await handler(new Request("https://example.com/auth-access/recovery", {
    method: "POST", body: JSON.stringify({ email: " User@example.com " }),
  }));
  assertEquals(res.status, 429);
  assertEquals(res.headers.get("retry-after"), "47");
});

Deno.test("verify-recovery uses the recovery code type and a purpose-specific guard", async () => {
  const handler = createAuthAccessHandler({
    ...defaultDeps,
    beginOtpVerify: async (_ip, guardKey) => {
      assertEquals(guardKey, "recovery:user@example.com");
      return {
        rate: { allowed: true, retry_after_seconds: 0 },
        status: { locked: false, busy: false, retry_after_seconds: 0, failures: 0, last_sent_at: null },
      };
    },
    verifyOtpWithAuth: async (email, code, type) => {
      assertEquals([email, code, type], ["user@example.com", "012345", "recovery"]);
      return { session: { accessToken: "access", refreshToken: "refresh", expiresIn: 3600, tokenType: "bearer", userId: "owner" } };
    },
    finishOtpVerify: async (guardKey, _id, outcome) => {
      assertEquals([guardKey, outcome], ["recovery:user@example.com", "success"]);
      return {};
    },
  });
  const res = await handler(new Request("https://example.com/auth-access/verify-recovery", {
    method: "POST", body: JSON.stringify({ email: "user@example.com", token: "012345" }),
  }));
  assertEquals(res.status, 200);
  assertEquals(res.headers.get("cache-control"), "private, no-store");
});
