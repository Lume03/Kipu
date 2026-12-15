export type RpcCall = {
  name: string;
  args: Record<string, unknown>;
  authorization: string;
};

type RpcError = {
  code: string;
  status: number;
  retryAfterSeconds?: number;
};

type RpcResult = { data?: unknown; error?: RpcError };

export type Dependencies = {
  rpc: (call: RpcCall) => Promise<RpcResult>;
};

const json = (
  body: unknown,
  status = 200,
  headers: Record<string, string> = {},
) =>
  new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      ...headers,
    },
  });

function authenticated(request: Request): string | null {
  const value = request.headers.get("authorization");
  if (!value?.startsWith("Bearer ")) return null;

  try {
    const encoded = value.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const payload = JSON.parse(atob(encoded));
    return payload.sub && (!payload.exp || payload.exp * 1000 > Date.now())
      ? value
      : null;
  } catch {
    return null;
  }
}

function validSelection(value: unknown): value is Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) return false;

  const selection = value as Record<string, unknown>;
  const keys = Object.keys(selection).sort().join(",");
  return keys ===
      "contract_version,operation_id,selected_at,selection,selection_revision" &&
    selection.contract_version === 1 &&
    typeof selection.operation_id === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
      .test(selection.operation_id) &&
    typeof selection.selection_revision === "string" &&
    /^[1-9][0-9]*$/.test(selection.selection_revision) &&
    ["FREE", "TRIAL_INTENT", "PREMIUM_INTENT"].includes(
      String(selection.selection),
    ) &&
    typeof selection.selected_at === "string" &&
    /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,6})?Z$/.test(
      selection.selected_at,
    ) &&
    !Number.isNaN(Date.parse(selection.selected_at));
}

const quotaLimits: Record<string, number> = {
  INSTRUMENTS: 4,
  CUSTOM_CATEGORIES: 10, // SQL enforces five EXPENSE + five INCOME roots.
  DEBTS: 2,
  GOALS: 2,
  BUDGETS: 2,
};

const quotaResourceTypes: Record<string, string> = {
  INSTRUMENTS: "ACCOUNT|CARD",
  CUSTOM_CATEGORIES: "CATEGORY_ROOT",
  DEBTS: "DEBT",
  GOALS: "GOAL",
  BUDGETS: "BUDGET",
};

function validQuotaSelection(value: unknown): value is Record<string, unknown> {
  if (!value || typeof value !== "object" || Array.isArray(value)) return false;
  const selection = value as Record<string, unknown>;
  if (Object.keys(selection).sort().join(",") !==
    "contract_version,feature_key,items,operation_id,selection_revision") return false;
  if (selection.contract_version !== 1 ||
    typeof selection.operation_id !== "string" ||
    !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(selection.operation_id) ||
    typeof selection.selection_revision !== "string" ||
    !/^[1-9][0-9]*$/.test(selection.selection_revision) ||
    typeof selection.feature_key !== "string" ||
    !(selection.feature_key in quotaLimits) ||
    !Array.isArray(selection.items) || selection.items.length > quotaLimits[selection.feature_key]) return false;

  const ids = new Set<string>();
  return selection.items.every((item) => {
    if (!item || typeof item !== "object" || Array.isArray(item)) return false;
    const row = item as Record<string, unknown>;
    if (Object.keys(row).sort().join(",") !== "resource_id,resource_type" ||
      typeof row.resource_id !== "string" ||
      !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(row.resource_id) ||
      typeof row.resource_type !== "string" ||
      !quotaResourceTypes[selection.feature_key as string].split("|").includes(row.resource_type) ||
      ids.has(row.resource_id)) return false;
    ids.add(row.resource_id);
    return true;
  });
}

export function createPlansHandler(deps: Dependencies) {
  return async (request: Request): Promise<Response> => {
    const authorization = authenticated(request);
    if (!authorization) {
      return json({ code: "UNAUTHENTICATED", retryable: true }, 401);
    }

    const path = new URL(request.url).pathname.split("/").pop();
    let name: string;
    let args: Record<string, unknown> = {};

    if (path === "eligibility") {
      if (request.method !== "GET") return new Response(null, { status: 405 });
      name = "get_trial_eligibility";
    } else if (path === "selection") {
      if (request.method !== "POST") return new Response(null, { status: 405 });
      if (
        !request.headers.get("content-type")?.toLowerCase().startsWith(
          "application/json",
        )
      ) {
        return new Response(null, { status: 415 });
      }

      let body: unknown;
      try {
        body = await request.json();
      } catch {
        return json({ code: "INVALID_REQUEST", retryable: false }, 400);
      }
      if ((body as Record<string, unknown>)?.contract_version !== 1) {
        return json({ code: "UNSUPPORTED_VERSION", retryable: false }, 400);
      }
      if (!validSelection(body)) {
        return json({ code: "INVALID_REQUEST", retryable: false }, 400);
      }

      name = "apply_plan_selection";
      args = body;
    } else if (path === "quota-selection") {
      if (request.method !== "POST") return new Response(null, { status: 405 });
      if (!request.headers.get("content-type")?.toLowerCase().startsWith("application/json")) {
        return new Response(null, { status: 415 });
      }
      let body: unknown;
      try {
        body = await request.json();
      } catch {
        return json({ code: "INVALID_REQUEST", retryable: false }, 400);
      }
      if ((body as Record<string, unknown>)?.contract_version !== 1) {
        return json({ code: "UNSUPPORTED_VERSION", retryable: false }, 400);
      }
      if (!validQuotaSelection(body)) {
        return json({ code: "INVALID_REQUEST", retryable: false }, 400);
      }
      name = "apply_plan_quota_selection";
      args = body;
    } else {
      return new Response(null, { status: 404 });
    }

    let result: RpcResult;
    try {
      result = await deps.rpc({ name, args, authorization });
    } catch {
      return json({ code: "UNAVAILABLE", retryable: true }, 503);
    }

    if (result.error) {
      const isQuotaConflict = name === "apply_plan_quota_selection" &&
        result.error.status === 409;
      const code = isQuotaConflict
        ? "UNAVAILABLE"
        : result.error.code === "UNAVAILABLE" &&
            result.error.status >= 400 &&
            result.error.status < 500 &&
            result.error.status !== 408 &&
            result.error.status !== 429
        ? mapRpcErrorCode(result.error.status)
        : result.error.code;
      const retryable = code === "UNAUTHENTICATED" ||
        code === "UNAVAILABLE";
      const extra = result.error.retryAfterSeconds == null
        ? {}
        : { retry_after_seconds: result.error.retryAfterSeconds };
      const headers: Record<string, string> =
        result.error.retryAfterSeconds == null
          ? {}
          : { "retry-after": String(result.error.retryAfterSeconds) };
      return json(
        { code, retryable, ...extra },
        result.error.status,
        headers,
      );
    }
    return json(result.data);
  };
}

export function mapRpcErrorCode(status: number): string {
  if (status === 401) return "UNAUTHENTICATED";
  if (status === 403) return "FORBIDDEN";
  if (status === 409) return "CONFLICT";
  if (status >= 400 && status < 500 && status !== 408 && status !== 429) {
    return "INVALID_REQUEST";
  }
  return "UNAVAILABLE";
}

export function createSupabaseRpc(
  fetchImpl: typeof fetch = fetch,
  env: { get(name: string): string | undefined } = Deno.env,
): Dependencies["rpc"] {
  return async ({ name, args, authorization }) => {
    const baseUrl = env.get("SUPABASE_URL");
    const apiKey = env.get("SUPABASE_ANON_KEY") ??
      env.get("SUPABASE_PUBLISHABLE_KEY");
    if (!baseUrl || !apiKey) {
      return { error: { code: "UNAVAILABLE", status: 503 } };
    }

    const rpcArgs = name === "apply_plan_selection" || name === "apply_plan_quota_selection"
      ? Object.fromEntries(
        Object.entries(args).map(([key, value]) => [`p_${key}`, value]),
      )
      : args;
    const response = await fetchImpl(`${baseUrl}/rest/v1/rpc/${name}`, {
      method: "POST",
      headers: {
        authorization,
        apikey: apiKey,
        "content-type": "application/json",
      },
      body: JSON.stringify(rpcArgs),
    });
    if (!response.ok) {
      const status = response.status;
      const code = name === "apply_plan_quota_selection" && status === 409
        ? "UNAVAILABLE"
        : mapRpcErrorCode(status);
      const retryAfter = response.headers.get("retry-after");
      const retryAfterSeconds = retryAfter == null
        ? undefined
        : Number.parseInt(retryAfter, 10);
      return {
        error: {
          code,
          status,
          ...(Number.isNaN(retryAfterSeconds) ? {} : { retryAfterSeconds }),
        },
      };
    }

    const data = await response.json();
    return {
      data: (name === "apply_plan_selection" || name === "apply_plan_quota_selection") && Array.isArray(data)
        ? data[0]
        : data,
    };
  };
}

if (import.meta.main) {
  Deno.serve(createPlansHandler({ rpc: createSupabaseRpc() }));
}
