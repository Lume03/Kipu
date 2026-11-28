import { movementAiDependencies } from "../_shared/movement-ai.ts";
import { createParseMovementHandler } from "../parse-movement/index.ts";
import { createInterpretActionHandler } from "./index.ts";

function assertEquals(actual: unknown, expected: unknown) {
  const left = JSON.stringify(actual);
  const right = JSON.stringify(expected);
  if (left !== right) throw new Error(`Expected ${right}, received ${left}`);
}

const input = {
  texto: "Pasé 200 de BCP a Yape",
  fecha_hoy: "2026-11-28",
  categorias: ["Comida", "Transporte"],
  cuentas: ["BCP", "Yape", "Visa"],
  moneda: "PEN",
  cuentas_detalle: [
    { nombre: "BCP", tipo: "banco" },
    { nombre: "Yape", tipo: "billetera" },
    { nombre: "Visa", tipo: "tarjeta_credito" },
  ],
};
const empty = {
  movimientos: null,
  transferencia: null,
  meta: null,
  presupuesto: null,
  deuda: null,
};
const transfer = {
  monto: 200,
  cuenta_origen: "BCP",
  cuenta_destino: "Yape",
  fecha: null,
  nota: null,
  confianza: 0.9,
};
const goal = {
  nombre: "viaje a Cusco",
  monto_objetivo: 3000,
  fecha_limite: "2027-07-31",
  idea: "trip",
  cuenta: null,
  confianza: 0.9,
};
const budget = {
  nombre: "Comida",
  categorias: ["Comida"],
  limite: 600,
  periodo: "mensual",
  fecha_inicio: null,
  confianza: 0.9,
};
const installments = {
  numero: 12,
  monto_cuota: 480,
  interes_anual: null,
  frecuencia: "mensual",
  cuotas_pagadas: 0,
};
const debt = {
  direccion: "debo",
  contraparte: "Juan",
  monto: 5000,
  fecha_vencimiento: null,
  cuenta: null,
  cuotas: installments,
  confianza: 0.9,
};
function action<K extends keyof typeof empty>(kind: K, draft: object) {
  return { accion: kind, motivo: null, ...empty, [kind]: draft };
}

type Deps = Parameters<typeof createInterpretActionHandler>[0];
const allowed = { code: null, used: 1, limit: 20, reset_on: "2026-12-01" };

function harness(
  outputs: unknown[] = [action("transferencia", transfer)],
  overrides: Partial<Deps> = {},
) {
  const actions: string[] = [];
  const signals: (AbortSignal | null | undefined)[] = [];
  const deps: Deps = {
    key: "test-key",
    model: "test-model",
    authenticate: (token) =>
      Promise.resolve(token === "test-jwt" ? "test-owner" : null),
    canUseProvider: () => true,
    quota: (owner, operation) => {
      assertEquals(owner, "test-owner");
      actions.push(operation);
      return Promise.resolve({
        ...allowed,
        used: operation === "status" ? 0 : 1,
      });
    },
    fetchImpl: (_url, init) => {
      const output = outputs[signals.length];
      signals.push(init?.signal);
      return Promise.resolve(Response.json({
        candidates: [{
          content: { parts: [{ text: JSON.stringify(output) }] },
        }],
      }));
    },
    ...overrides,
  };
  const handle = createInterpretActionHandler(deps);
  return {
    deps,
    actions,
    signals,
    request: (method = "POST", payload: unknown = input, token = "test-jwt") =>
      handle(
        new Request("https://test.invalid", {
          method,
          headers: {
            "content-type": "application/json",
            ...(token && { authorization: `Bearer ${token}` }),
          },
          body: method === "POST"
            ? typeof payload === "string" ? payload : JSON.stringify(payload)
            : undefined,
        }),
      ),
  };
}

async function bodyFor(output: unknown, texto = input.texto) {
  const response = await harness([output]).request("POST", { ...input, texto });
  assertEquals(response.status, 200);
  return response.json();
}

Deno.test("JWT gates interpretation but OPTIONS permits unauthenticated preflight", async () => {
  const app = harness();
  for (const token of ["", "invalid"]) {
    const denied = await app.request("POST", input, token);
    assertEquals(denied.status, 401);
    assertEquals((await denied.json()).code, "UNAUTHENTICATED");
  }
  const preflight = await app.request("OPTIONS", null, "");
  assertEquals(preflight.status, 204);
  assertEquals(
    preflight.headers.get("access-control-allow-methods"),
    "GET, POST, OPTIONS",
  );
  assertEquals(preflight.headers.get("cache-control"), "no-store");
  assertEquals(app.actions, []);
  assertEquals((await app.request()).status, 200);
  assertEquals(app.actions, ["consume"]);
});

Deno.test("GET reads quota without reserving or calling Gemini", async () => {
  const app = harness();
  const response = await app.request("GET");
  assertEquals(response.status, 200);
  assertEquals(response.headers.get("cache-control"), "no-store");
  assertEquals(await response.json(), { quota: { ...allowed, used: 0 } });
  assertEquals(app.actions, ["status"]);
  assertEquals(app.signals.length, 0);
});

Deno.test("production switch and QA allowlist gate the provider", async () => {
  for (
    const [production, qa, status] of [
      ["false", "other-owner", 403],
      ["false", "other-owner, test-owner", 200],
      ["true", "", 200],
    ] as const
  ) {
    const vars: Record<string, string> = {
      SUPABASE_URL: "https://test.invalid",
      SUPABASE_ANON_KEY: "test-anon",
      SUPABASE_SERVICE_ROLE_KEY: "test-service",
      GEMINI_PRODUCTION_ENABLED: production,
      GEMINI_QA_USER_ID: qa,
      GEMINI_API_KEY: "test-key",
    };
    const { canUseProvider } = movementAiDependencies(
      {
        get: (key: string) => vars[key],
      } as typeof Deno.env,
      "interpret-action",
    );
    const app = harness(undefined, { canUseProvider });
    assertEquals((await app.request()).status, status);
    assertEquals(app.signals.length, status === 200 ? 1 : 0);
  }
});

Deno.test("accepts 300 characters and 64 KiB, rejects the next character or byte", async () => {
  const app = harness([
    action("transferencia", transfer),
    action("transferencia", transfer),
  ]);
  const body = JSON.stringify({ ...input, texto: "á".repeat(300) });
  const padded = body +
    " ".repeat(64 * 1024 - new TextEncoder().encode(body).length);
  assertEquals((await app.request("POST", body)).status, 200);
  assertEquals((await app.request("POST", padded)).status, 200);
  assertEquals((await app.request("POST", padded + " ")).status, 400);
  assertEquals(
    (await app.request("POST", { ...input, texto: "á".repeat(301) })).status,
    400,
  );
  assertEquals(app.actions, ["consume", "consume"]);
});

Deno.test("rejects malformed account details and disallowed identifiers before reserving quota", async () => {
  const app = harness([]);
  const invalid = [
    { cuentas_detalle: "BCP" },
    { cuentas_detalle: [{ nombre: "BCP", tipo: "checking" }] },
    { cuentas_detalle: [{ nombre: 1, tipo: "banco" }] },
    { cuentas_detalle: [{ nombre: "BCP", tipo: "banco", saldo: 20 }] },
    { cuentas_detalle: [{ nombre: "qa@example.test", tipo: "banco" }] },
    { texto: "Pagué a qa@example.test" },
    { texto: "Pagué con 4111111111111111" },
    { categorias: ["0d853457-6492-41e5-a6b6-d9c84146e739"] },
  ];
  for (const fields of invalid) {
    const response = await app.request("POST", { ...input, ...fields });
    assertEquals(response.status, 400);
    assertEquals((await response.json()).code, "INVALID_REQUEST");
  }
  assertEquals(app.actions, []);
  assertEquals(app.signals.length, 0);
});

Deno.test("both endpoints draw from the same monthly quota dependency", async () => {
  let used = 19;
  const quota: Deps["quota"] = (_owner, operation) => {
    const code = operation !== "status" && used >= 20
      ? "QUOTA_EXHAUSTED"
      : null;
    if (operation === "consume" && code === null) used++;
    return Promise.resolve({ ...allowed, code, used });
  };
  const app = harness(undefined, { quota });
  assertEquals((await (await app.request()).json()).quota.used, 20);
  const { reportProvider: _, ...deps } = app.deps;
  const parse = createParseMovementHandler(deps);
  const { cuentas_detalle: _details, ...movementInput } = input;
  const response = await parse(
    new Request("https://test.invalid", {
      method: "POST",
      headers: {
        authorization: "Bearer test-jwt",
        "content-type": "application/json",
      },
      body: JSON.stringify(movementInput),
    }),
  );
  assertEquals(response.status, 429);
  assertEquals((await response.json()).code, "QUOTA_EXHAUSTED");
  assertEquals(app.signals.length, 1);
});

Deno.test("daily quota blocks both an initial call and a retry", async () => {
  for (const denied of ["consume", "retry"]) {
    const app = harness([null], {
      quota: (_owner, op) =>
        Promise.resolve({
          ...allowed,
          code: op === denied ? "DAILY_LIMIT" : null,
        }),
    });
    const response = await app.request();
    assertEquals(response.status, denied === "consume" ? 429 : 502);
    assertEquals(
      (await response.json()).code,
      denied === "consume" ? "DAILY_LIMIT" : "INVALID_MODEL_OUTPUT",
    );
    assertEquals(app.signals.length, denied === "consume" ? 0 : 1);
  }
});

Deno.test("an invalid provider result retries once within a single eight-second window", async () => {
  const timeout = AbortSignal.timeout;
  const requested: number[] = [];
  AbortSignal.timeout = (milliseconds) => {
    requested.push(milliseconds);
    return timeout.call(AbortSignal, milliseconds);
  };
  try {
    const app = harness([null, action("transferencia", transfer)]);
    assertEquals((await app.request()).status, 200);
    assertEquals(app.actions, ["consume", "retry"]);
    assertEquals(app.signals.length, 2);
    assertEquals(app.signals[0] === app.signals[1], true);
    assertEquals(requested, [8_000]);
  } finally {
    AbortSignal.timeout = timeout;
  }
});

for (
  const [name, output] of [
    ["two populated blocks", {
      ...action("transferencia", transfer),
      meta: goal,
    }],
    [
      "an invalid period",
      action("presupuesto", { ...budget, periodo: "anual" }),
    ],
    ["an invalid reason", { accion: "ninguna", motivo: "another", ...empty }],
    ["zero amount", action("transferencia", { ...transfer, monto: 0 })],
    [
      "an amount above the limit",
      action("transferencia", { ...transfer, monto: 1_000_000_000 }),
    ],
    [
      "an amount with three decimals",
      action("transferencia", { ...transfer, monto: 2.345 }),
    ],
    [
      "out-of-range installment count",
      action("deuda", { ...debt, cuotas: { ...installments, numero: 121 } }),
    ],
    [
      "paid installments equal to count",
      action("deuda", {
        ...debt,
        cuotas: { ...installments, cuotas_pagadas: 12 },
      }),
    ],
  ] as const
) {
  Deno.test(`rejects model output with ${name}`, async () => {
    const app = harness([output, output]);
    const response = await app.request();
    assertEquals(response.status, 502);
    assertEquals((await response.json()).code, "INVALID_MODEL_OUTPUT");
    assertEquals(app.actions, ["consume", "retry"]);
  });
}

Deno.test("accepts the smallest and largest valid amounts", async () => {
  for (const monto of [0.01, 999_999_999.99]) {
    assertEquals(
      (await bodyFor(action("transferencia", { ...transfer, monto })))
        .transferencia.monto,
      monto,
    );
  }
});

Deno.test("clears unknown transfer accounts and equal destinations", async () => {
  const foreign = {
    ...transfer,
    cuenta_origen: "Another bank",
    cuenta_destino: "Another wallet",
  };
  assertEquals(
    (await bodyFor(action("transferencia", foreign))).transferencia,
    { ...transfer, cuenta_origen: null, cuenta_destino: null },
  );
  const equal = { ...transfer, cuenta_destino: "BCP" };
  assertEquals((await bodyFor(action("transferencia", equal))).transferencia, {
    ...transfer,
    cuenta_destino: null,
  });
});

Deno.test("a credit card payment keeps only a credit card as destination", async () => {
  for (const name of ["Yape", "Visa"]) {
    const output = await bodyFor(
      action("transferencia", { ...transfer, cuenta_destino: name }),
      "Pagué 200 de mi Visa",
    );
    assertEquals(
      output.transferencia.cuenta_destino,
      name === "Visa" ? "Visa" : null,
    );
  }
});

Deno.test("a goal keeps grounded words and resolves bare July to the next July", async () => {
  const phrase = "Quiero ahorrar 3000 para un viaje a Cusco en julio";
  const output = await bodyFor(
    action("meta", {
      ...goal,
      nombre: "Viaje a Lima",
      fecha_limite: "2026-07-31",
    }),
    phrase,
  );
  assertEquals(output.meta, { ...goal, nombre: null });
  assertEquals(
    (await bodyFor(action("meta", goal), phrase)).meta.nombre,
    goal.nombre,
  );
});

Deno.test("an explicit goal deadline takes precedence over a month in the goal description", async () => {
  for (
    const [explicit, expected] of [
      ["2027-06-30", "2027-06-30"],
      ["2026-06-30", null],
    ]
  ) {
    const output = await bodyFor(
      action("meta", goal),
      `Quiero ahorrar 3000 para un viaje a Cusco en julio, con fecha límite ${explicit}`,
    );
    assertEquals(output.meta.fecha_limite, expected);
  }
});

Deno.test("a budget filters unknown categories and removes repeats", async () => {
  const output = await bodyFor(
    action("presupuesto", {
      ...budget,
      categorias: ["Comida", "Unknown", "Comida", "Transporte"],
    }),
    "No quiero gastar más de 600 al mes en comida",
  );
  assertEquals(output.presupuesto.categorias, ["Comida", "Transporte"]);
});

Deno.test("a debt loses an invented counterparty and a payment below the principal", async () => {
  const output = await bodyFor(
    action("deuda", {
      ...debt,
      contraparte: "Ana",
      cuotas: { ...installments, monto_cuota: 400 },
    }),
    "El banco me prestó 5000 en 12 cuotas",
  );
  assertEquals(output.deuda.contraparte, null);
  assertEquals(output.deuda.cuotas, { ...installments, monto_cuota: null });
});

for (
  const [motivo, phrase] of [
    ["mixta", "Gasté 20 en taxi y quiero ahorrar para Cusco"],
    ["sin_accion", "Buenos días"],
    ["otra_moneda", "Quiero ahorrar 100 euros"],
  ]
) {
  Deno.test(`ninguna admits the reason ${motivo}`, async () => {
    const result = { accion: "ninguna", motivo, ...empty };
    assertEquals(await bodyFor(result, phrase), { ...result, quota: allowed });
  });
}

Deno.test("provider events contain only attempt metadata and sanitized counts", async () => {
  const events: unknown[] = [];
  const reportProvider: Deps["reportProvider"] = (event) => events.push(event);
  const ok = harness([null, action("deuda", debt)], { reportProvider });
  assertEquals(
    (await ok.request("POST", { ...input, texto: "Le debo 5000 a Juan" }))
      .status,
    200,
  );
  const error = harness([], {
    reportProvider,
    fetchImpl: () =>
      Promise.resolve(new Response("private data", { status: 429 })),
  });
  assertEquals((await error.request()).status, 503);
  assertEquals(events, [
    { outcome: "invalid_output", attempt: 1 },
    {
      outcome: "ok",
      attempt: 2,
      accion: "deuda",
      movements: 0,
      with_amount: 1,
    },
    { outcome: "http_error", attempt: 1, status: 429 },
  ]);
});
