import { createPlansHandler, createSupabaseRpc } from "./index.ts";

type RpcCall = {
  name: string;
  args: Record<string, unknown>;
  authorization: string;
};

type RpcReply = {
  data?: unknown;
  error?: { code: string; status: number; retryAfterSeconds?: number };
};

const validJwt = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9." +
  "eyJzdWIiOiIxMDAwMDAwMC0wMDAwLTQwMDAtODAwMC0wMDAwMDAwMDAwMDEiLCJyb2xlIjoiYXV0aGVudGljYXRlZCIsImV4cCI6NDEwMjQ0NDgwMH0.signature";

const selectionRequest = {
  contract_version: 1,
  operation_id: "5d92af34-c725-4a1a-a863-2c93fa214c86",
  selection_revision: "3",
  selection: "PREMIUM_INTENT",
  selected_at: "2026-09-14T15:03:12.123456Z",
};

const selectionResponse = {
  contract_version: 1,
  operation_id: selectionRequest.operation_id,
  result: "APPLIED",
  accepted_revision: "3",
  current_preference: {
    selection: "PREMIUM_INTENT",
    selected_at: selectionRequest.selected_at,
    updated_at: "2026-09-15T12:00:00.000000Z",
  },
  free_limits: {
    policy_version: 1,
    instruments: 4,
    custom_categories: 5,
    debts: 2,
    goals: 2,
    budgets: 2,
  },
  server_time: "2026-09-15T12:00:00.000000Z",
};

const quotaSelectionRequest = {
  contract_version: 1,
  operation_id: "6d92af34-c725-4a1a-a863-2c93fa214c86",
  feature_key: "INSTRUMENTS",
  selection_revision: "1",
  items: [
    { resource_id: "62000000-0000-4000-8000-000000000001", resource_type: "ACCOUNT" },
    { resource_id: "62000000-0000-4000-8000-000000000002", resource_type: "CARD" },
  ],
};

const quotaSelectionResponse = {
  contract_version: 1,
  operation_id: quotaSelectionRequest.operation_id,
  result: "APPLIED",
  feature_key: "INSTRUMENTS",
  accepted_revision: "1",
  current_items: quotaSelectionRequest.items,
  server_time: "2026-09-23T12:00:00.000000Z",
};

function assert(condition: unknown, message: string): asserts condition {
  if (!condition) throw new Error(message);
}

function assertEquals(
  actual: unknown,
  expected: unknown,
  message = "values differ",
) {
  const left = JSON.stringify(actual);
  const right = JSON.stringify(expected);
  if (left !== right) {
    throw new Error(`${message}: expected ${right}, got ${left}`);
  }
}

function request(path: string, init: RequestInit = {}) {
  return new Request(`http://localhost/functions/v1/plans${path}`, init);
}

function harness(reply: RpcReply) {
  const calls: RpcCall[] = [];
  const handler = createPlansHandler({
    rpc: (call: RpcCall) => {
      calls.push(call);
      return Promise.resolve(reply);
    },
  });
  return { handler, calls };
}

Deno.test("GET /plans/eligibility forwards the caller JWT and returns conservative UNKNOWN", async () => {
  const unknown = {
    status: "UNKNOWN",
    source: "UNAVAILABLE",
    verified_at: null,
    valid_until: null,
  };
  const { handler, calls } = harness({ data: unknown });
  const response = await handler(
    request("/eligibility", {
      headers: { authorization: `Bearer ${validJwt}` },
    }),
  );

  assertEquals(response.status, 200);
  assertEquals(
    response.headers.get("content-type"),
    "application/json; charset=utf-8",
  );
  assertEquals(await response.json(), unknown);
  assertEquals(calls, [{
    name: "get_trial_eligibility",
    args: {},
    authorization: `Bearer ${validJwt}`,
  }]);
});

Deno.test("POST /plans/selection delegates the exact typed payload and returns the contract", async () => {
  const { handler, calls } = harness({ data: selectionResponse });
  const response = await handler(request("/selection", {
    method: "POST",
    headers: {
      authorization: `Bearer ${validJwt}`,
      "content-type": "application/json",
    },
    body: JSON.stringify(selectionRequest),
  }));

  assertEquals(response.status, 200);
  assertEquals(await response.json(), selectionResponse);
  assertEquals(calls, [{
    name: "apply_plan_selection",
    args: selectionRequest,
    authorization: `Bearer ${validJwt}`,
  }]);
  assert(
    !("user_id" in calls[0].args),
    "user identity must come from the JWT, never the body",
  );
});

Deno.test("POST /plans/quota-selection delegates typed resources without trusting a body owner", async () => {
  const { handler, calls } = harness({ data: quotaSelectionResponse });
  const response = await handler(request("/quota-selection", {
    method: "POST",
    headers: { authorization: `Bearer ${validJwt}`, "content-type": "application/json" },
    body: JSON.stringify(quotaSelectionRequest),
  }));

  assertEquals(response.status, 200);
  assertEquals(await response.json(), quotaSelectionResponse);
  assertEquals(calls, [{
    name: "apply_plan_quota_selection",
    args: quotaSelectionRequest,
    authorization: `Bearer ${validJwt}`,
  }]);
  assert(!("user_id" in calls[0].args), "owner must come from JWT");
});

Deno.test("quota-selection rejects malformed, duplicate, over-limit, or group-mismatched resources before RPC", async () => {
  const tooMany = Array.from({ length: 5 }, (_, index) => ({
    resource_id: `62000000-0000-4000-8000-${String(index + 1).padStart(12, "0")}`,
    resource_type: "ACCOUNT",
  }));
  const invalid: Array<Record<string, unknown>> = [
    { ...quotaSelectionRequest, items: tooMany },
    { ...quotaSelectionRequest, items: [quotaSelectionRequest.items[0], quotaSelectionRequest.items[0]] },
    { ...quotaSelectionRequest, items: [{ resource_id: "bad", resource_type: "ACCOUNT" }] },
    { ...quotaSelectionRequest, items: [{ resource_id: "62000000-0000-4000-8000-000000000003", resource_type: "DEBT" }] },
    { ...quotaSelectionRequest, user_id: "51000000-0000-4000-8000-000000000001" },
  ];
  for (const body of invalid) {
    const { handler, calls } = harness({ data: quotaSelectionResponse });
    const response = await handler(request("/quota-selection", {
      method: "POST",
      headers: { authorization: `Bearer ${validJwt}`, "content-type": "application/json" },
      body: JSON.stringify(body),
    }));
    assertEquals(response.status, 400);
    assertEquals(await response.json(), { code: "INVALID_REQUEST", retryable: false });
    assertEquals(calls.length, 0);
  }
});

Deno.test("all APPLIED, DUPLICATE, STALE and CONFLICT outcomes remain HTTP 200", async () => {
  for (const result of ["APPLIED", "DUPLICATE", "STALE", "CONFLICT"]) {
    const { handler } = harness({ data: { ...selectionResponse, result } });
    const response = await handler(request("/selection", {
      method: "POST",
      headers: {
        authorization: `Bearer ${validJwt}`,
        "content-type": "application/json; charset=utf-8",
      },
      body: JSON.stringify(selectionRequest),
    }));
    assertEquals(
      response.status,
      200,
      `${result} must be a successful reconciliation response`,
    );
    assertEquals((await response.json()).result, result);
  }
});

Deno.test("missing, malformed and expired JWTs return retryable UNAUTHENTICATED without RPC calls", async () => {
  const expiredJwt =
    "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiIxMDAwMDAwMC0wMDAwLTQwMDAtODAwMC0wMDAwMDAwMDAwMDEiLCJleHAiOjF9.signature";
  for (
    const authorization of [
      undefined,
      "Basic credentials",
      "Bearer not-a-jwt",
      `Bearer ${expiredJwt}`,
    ]
  ) {
    const { handler, calls } = harness({ data: selectionResponse });
    const headers = authorization ? { authorization } : undefined;
    const response = await handler(request("/eligibility", { headers }));
    assertEquals(response.status, 401);
    assertEquals(await response.json(), {
      code: "UNAUTHENTICATED",
      retryable: true,
    });
    assertEquals(
      calls.length,
      0,
      "invalid JWT must be rejected before database access",
    );
  }
});

Deno.test("method and media validation happen before RPC execution", async () => {
  const cases: Array<[Request, number]> = [
    [
      request("/eligibility", {
        method: "POST",
        headers: { authorization: `Bearer ${validJwt}` },
      }),
      405,
    ],
    [
      request("/selection", {
        method: "GET",
        headers: { authorization: `Bearer ${validJwt}` },
      }),
      405,
    ],
    [
      request("/selection", {
        method: "POST",
        headers: {
          authorization: `Bearer ${validJwt}`,
          "content-type": "text/plain",
        },
        body: "{}",
      }),
      415,
    ],
  ];
  for (const [input, status] of cases) {
    const { handler, calls } = harness({ data: selectionResponse });
    const response = await handler(input);
    assertEquals(response.status, status);
    assertEquals(calls.length, 0);
  }
});

Deno.test("invalid payload and unsupported version have distinct terminal bodies", async () => {
  const cases: Array<[Record<string, unknown>, string]> = [
    [{ ...selectionRequest, contract_version: 2 }, "UNSUPPORTED_VERSION"],
    [{ ...selectionRequest, selection_revision: 3 }, "INVALID_REQUEST"],
    [{ ...selectionRequest, selection_revision: "0" }, "INVALID_REQUEST"],
    [{ ...selectionRequest, selection: "PREMIUM" }, "INVALID_REQUEST"],
    [
      { ...selectionRequest, selected_at: "2026-09-14T15:03:12.1234567Z" },
      "INVALID_REQUEST",
    ],
    [
      { ...selectionRequest, user_id: "50000000-0000-4000-8000-000000000005" },
      "INVALID_REQUEST",
    ],
  ];
  for (const [body, code] of cases) {
    const { handler, calls } = harness({ data: selectionResponse });
    const response = await handler(request("/selection", {
      method: "POST",
      headers: {
        authorization: `Bearer ${validJwt}`,
        "content-type": "application/json",
      },
      body: JSON.stringify(body),
    }));
    assertEquals(response.status, 400);
    assertEquals(await response.json(), { code, retryable: false });
    assertEquals(calls.length, 0);
  }
});

Deno.test("RPC errors map to status-specific safe bodies", async () => {
  const cases: Array<[RpcReply["error"], number, Record<string, unknown>]> = [
    [{ code: "UNAUTHENTICATED", status: 401 }, 401, {
      code: "UNAUTHENTICATED",
      retryable: true,
    }],
    [{ code: "FORBIDDEN", status: 403 }, 403, {
      code: "FORBIDDEN",
      retryable: false,
    }],
    [{ code: "UNAVAILABLE", status: 500 }, 500, {
      code: "UNAVAILABLE",
      retryable: true,
    }],
    [{ code: "UNAVAILABLE", status: 503 }, 503, {
      code: "UNAVAILABLE",
      retryable: true,
    }],
  ];
  for (const [error, status, body] of cases) {
    const { handler } = harness({ error });
    const response = await handler(
      request("/eligibility", {
        headers: { authorization: `Bearer ${validJwt}` },
      }),
    );
    assertEquals(response.status, status);
    assertEquals(await response.json(), body);
  }
});

Deno.test("429 propagates Retry-After in both header and retryable body", async () => {
  const { handler } = harness({
    error: { code: "UNAVAILABLE", status: 429, retryAfterSeconds: 17 },
  });
  const response = await handler(
    request("/eligibility", {
      headers: { authorization: `Bearer ${validJwt}` },
    }),
  );
  assertEquals(response.status, 429);
  assertEquals(response.headers.get("retry-after"), "17");
  assertEquals(await response.json(), {
    code: "UNAVAILABLE",
    retryable: true,
    retry_after_seconds: 17,
  });
});

Deno.test("selection has no billing, purchase, subscription, entitlement or access-cache side effects", async () => {
  const { handler, calls } = harness({ data: selectionResponse });
  await handler(request("/selection", {
    method: "POST",
    headers: {
      authorization: `Bearer ${validJwt}`,
      "content-type": "application/json",
    },
    body: JSON.stringify(selectionRequest),
  }));

  assertEquals(calls.length, 1);
  assertEquals(calls[0].name, "apply_plan_selection");
  const serialized = JSON.stringify(calls).toLowerCase();
  for (
    const forbidden of [
      "billing",
      "purchase",
      "subscription",
      "entitlement",
      "feature_access_cache",
    ]
  ) {
    assert(
      !serialized.includes(forbidden),
      `selection boundary must not call ${forbidden}`,
    );
  }
});

Deno.test("category quota accepts five plus five roots and rejects eleven before RPC", async () => {
  for (const count of [6, 10, 11]) {
    const h = harness({ data: quotaSelectionResponse });
    const items = Array.from({ length: count }, (_, i) => ({
      resource_id: `62000000-0000-4000-8000-${String(i + 1).padStart(12, "0")}`,
      resource_type: "CATEGORY_ROOT",
    }));
    const response = await h.handler(request("/quota-selection", {
      method: "POST", headers: { authorization: `Bearer ${validJwt}`, "content-type": "application/json" },
      body: JSON.stringify({ ...quotaSelectionRequest, feature_key: "CUSTOM_CATEGORIES", items }),
    }));
    assertEquals(response.status, count <= 10 ? 200 : 400);
    assertEquals(h.calls.length, count <= 10 ? 1 : 0);
    if (count <= 10) assertEquals(h.calls[0].args.items, items);
  }
});

Deno.test("createSupabaseRpc maps 4xx DB errors to non-retryable codes while keeping 408/429/5xx UNAVAILABLE", async () => {
  const cases: Array<[number, string]> = [
    [400, "INVALID_REQUEST"],
    [401, "UNAUTHENTICATED"],
    [403, "FORBIDDEN"],
    [404, "INVALID_REQUEST"],
    [408, "UNAVAILABLE"],
    [409, "CONFLICT"],
    [422, "INVALID_REQUEST"],
    [429, "UNAVAILABLE"],
    [500, "UNAVAILABLE"],
    [503, "UNAVAILABLE"],
  ];
  for (const [status, expectedCode] of cases) {
    const rpc = createSupabaseRpc(
      () => Promise.resolve(new Response("{}", { status })),
      {
        get: (name) =>
          name === "SUPABASE_URL"
            ? "https://kipu.test"
            : name === "SUPABASE_ANON_KEY"
            ? "anon-key"
            : undefined,
      },
    );
    const result = await rpc({
      name: "apply_plan_selection",
      args: selectionRequest,
      authorization: `Bearer ${validJwt}`,
    });
    assertEquals(result.error?.status, status, `status preserved for ${status}`);
    assertEquals(result.error?.code, expectedCode, `code mapping for ${status}`);
  }
});

Deno.test("handler maps 400, 409, and 422 RPC errors to non-retryable responses and preserves 408/429 retryability", async () => {
  const cases: Array<[RpcReply["error"], number, Record<string, unknown>]> = [
    [{ code: "INVALID_REQUEST", status: 400 }, 400, { code: "INVALID_REQUEST", retryable: false }],
    [{ code: "CONFLICT", status: 409 }, 409, { code: "CONFLICT", retryable: false }],
    [{ code: "INVALID_REQUEST", status: 422 }, 422, { code: "INVALID_REQUEST", retryable: false }],
    [{ code: "UNAVAILABLE", status: 400 }, 400, { code: "INVALID_REQUEST", retryable: false }],
    [{ code: "UNAVAILABLE", status: 409 }, 409, { code: "CONFLICT", retryable: false }],
    [{ code: "UNAVAILABLE", status: 408 }, 408, { code: "UNAVAILABLE", retryable: true }],
    [{ code: "UNAVAILABLE", status: 429 }, 429, { code: "UNAVAILABLE", retryable: true }],
  ];
  for (const [error, status, expectedBody] of cases) {
    const { handler } = harness({ error });
    const response = await handler(request("/selection", {
      method: "POST",
      headers: {
        authorization: `Bearer ${validJwt}`,
        "content-type": "application/json",
      },
      body: JSON.stringify(selectionRequest),
    }));
    assertEquals(response.status, status);
    assertEquals(await response.json(), expectedBody, `handler response for ${status}`);
  }
});

Deno.test("quota-selection keeps UNAVAILABLE retryable code for 409 conflicts", async () => {
  const rpc = createSupabaseRpc(
    () => Promise.resolve(new Response("{}", { status: 409 })),
    {
      get: (name) =>
        name === "SUPABASE_URL"
          ? "https://kipu.test"
          : name === "SUPABASE_ANON_KEY"
          ? "anon-key"
          : undefined,
    },
  );
  const rpcResult = await rpc({
    name: "apply_plan_quota_selection",
    args: quotaSelectionRequest,
    authorization: `Bearer ${validJwt}`,
  });
  assertEquals(rpcResult.error, { code: "UNAVAILABLE", status: 409 });

  for (const error of [{ code: "CONFLICT", status: 409 }, { code: "UNAVAILABLE", status: 409 }]) {
    const { handler } = harness({ error });
    const response = await handler(request("/quota-selection", {
      method: "POST",
      headers: {
        authorization: `Bearer ${validJwt}`,
        "content-type": "application/json",
      },
      body: JSON.stringify(quotaSelectionRequest),
    }));
    assertEquals(response.status, 409);
    assertEquals(await response.json(), { code: "UNAVAILABLE", retryable: true });
  }
});
