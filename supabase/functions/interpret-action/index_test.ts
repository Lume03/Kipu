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
  suscripcion: null,
  compra_en_cuotas: null,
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
const subscription = {
  comercio: "Claude",
  comercio_dicho: "Claude",
  dominio_sugerido: null,
  monto: 80,
  aproximado: true,
  cuenta: null,
  categoria: null,
  frecuencia: "mensual",
  intervalo: 1,
  proxima_fecha: null,
  ingreso: false,
  confianza: 0.9,
};
const creditInstallment = {
  monto: 400,
  cuotas: 12,
  sin_intereses: false,
  tea: null,
  cuenta: "Visa",
  categoria: null,
  comercio: "Adidas",
  comercio_dicho: "Adidas",
  dominio_sugerido: "adidas.com",
  producto: "Polo",
  fecha: null,
  nota: null,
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

Deno.test("a movement from interpret-action carries the same amount and brand review", async () => {
  const output = await bodyFor(
    action("movimientos", [{
      tipo: "gasto",
      monto: 3590,
      monto_alternativo: 35.90,
      categoria: null,
      cuenta: null,
      fecha: null,
      nota: null,
      comercio: "Steam",
      comercio_dicho: "Sting",
      dominio_sugerido: "steampowered.com",
      producto: "Left 4 Dead",
      confianza: 0.9,
    }]),
    "Gasté 3590 comprando Left 4 Dead en Sting",
  );
  const [draft] = output.movimientos;
  assertEquals(
    [draft.monto, draft.monto_alternativo, draft.comercio_sugerido],
    [3590, 35.90, "Steam"],
  );
});

Deno.test("subscription grounds the merchant, date, account and category and consumes the shared quota", async () => {
  const output = action("suscripcion", {
    ...subscription,
    cuenta: "BCP",
    categoria: "Comida",
  });
  const app = harness([output]);
  const response = await app.request("POST", {
    ...input,
    texto:
      "Tengo Claude y pago 80 soles aproximadamente con BCP, sería cada 28",
  });
  assertEquals(response.status, 200);
  const result = await response.json();
  assertEquals(result.accion, "suscripcion");
  assertEquals(result.suscripcion.comercio, "Claude");
  assertEquals(result.suscripcion.cuenta, "BCP");
  assertEquals(result.suscripcion.categoria, "Comida");
  assertEquals(result.suscripcion.aproximado, true);
  assertEquals(result.suscripcion.dia_mes, 28);
  assertEquals(result.suscripcion.proxima_fecha, "2026-11-28");
  assertEquals(result.quota, allowed);
  assertEquals(app.actions, ["consume"]);
});

Deno.test("recurring receipts stay income even when the model defaults to expense", async () => {
  for (const verb of ["Recibo", "Cobro"]) {
    const output = await bodyFor(
      action("suscripcion", {
        ...subscription,
        cuenta: "Visa",
        categoria: "Comida",
      }),
      `${verb} 1000 de honorarios cada mes con mi Visa`,
    );
    assertEquals(output.suscripcion.ingreso, true);
    assertEquals(output.suscripcion.cuenta, null);
    assertEquals(output.suscripcion.categoria, null);
  }
});

Deno.test("a recurring service name is not a payment account", async () => {
  const output = await bodyFor(
    action("suscripcion", {
      ...subscription,
      comercio: "Visa",
      comercio_dicho: "Visa",
      cuenta: "Visa",
    }),
    "Pago 80 al mes por mi membresía Visa en enero",
  );
  assertEquals(output.suscripcion.cuenta, null);
});

Deno.test("card payment keeps a credit card out of the origin", async () => {
  const output = await bodyFor(
    action("transferencia", {
      ...transfer,
      cuenta_origen: "Visa",
      cuenta_destino: "Visa",
    }),
    "Pagué 200 de mi Visa",
  );
  assertEquals(output.transferencia.cuenta_origen, null);
  assertEquals(output.transferencia.cuenta_destino, "Visa");
});

Deno.test("an empty movement result becomes sin_accion without an extra provider call", async () => {
  const app = harness([action("movimientos", [])]);
  const response = await app.request("POST", {
    ...input,
    texto: "Nada por registrar",
  });
  assertEquals(response.status, 200);
  assertEquals(await response.json(), {
    accion: "ninguna",
    motivo: "sin_accion",
    ...empty,
    quota: allowed,
  });
  assertEquals(app.actions, ["consume"]);
});

Deno.test("subscriptions distinguish a recurring calendar day from elapsed days and support recurring income", async () => {
  for (
    const [text, frequency, count, dayOfMonth, date, income] of [
      ["Pago Claude 80 cada 28 días", "dias", 28, null, null, false],
      ["Pago Claude 80 quincenal", "dias", 15, null, null, false],
      ["Pago Claude 80 cada 2 meses", "meses", 2, null, null, false],
      ["Pago Claude 80 el 5 de cada mes", "mensual", 1, 5, "2026-12-05", false],
      ["Pago Claude 80 los 28", "mensual", 1, 28, "2026-11-28", false],
      [
        "Me pagan 3000 de sueldo cada 30 con mi Visa",
        "mensual",
        1,
        30,
        "2026-11-30",
        true,
      ],
    ] as const
  ) {
    const result = (await bodyFor(
      action("suscripcion", {
        ...subscription,
        comercio: income ? "sueldo" : "Claude",
        comercio_dicho: income ? "sueldo" : "Claude",
        cuenta: "Visa",
        categoria: "Comida",
      }),
      text,
    )).suscripcion;
    assertEquals(result.frecuencia, frequency);
    assertEquals(result.intervalo, count);
    assertEquals(result.dia_mes, dayOfMonth);
    assertEquals(result.proxima_fecha, date);
    assertEquals(result.ingreso, income);
    assertEquals(result.aproximado, false);
    assertEquals(result.cuenta, null);
    if (income) assertEquals(result.categoria, null);
  }
});

Deno.test("subscription rejects invalid provider fields and discards ungrounded labels", async () => {
  const invalid = [
    { frecuencia: "diaria" },
    { intervalo: 0 },
    { intervalo: 366 },
    { intervalo: 1.5 },
    { proxima_fecha: "2026-02-30" },
  ];
  for (const fields of invalid) {
    const app = harness([
      action("suscripcion", { ...subscription, ...fields }),
    ]);
    const response = await app.request("POST", {
      ...input,
      texto: "Pago Claude 80 cada mes",
    });
    assertEquals(response.status, 502);
  }
  const ungrounded = await bodyFor(
    action("suscripcion", {
      ...subscription,
      cuenta: "Otra",
      categoria: "Inexistente",
    }),
    "Pago Netflix 80 cada mes",
  );
  assertEquals(ungrounded.suscripcion.comercio, null);
  assertEquals(ungrounded.suscripcion.cuenta, null);
  assertEquals(ungrounded.suscripcion.categoria, null);
  const suggestion = await bodyFor(
    action("suscripcion", {
      ...subscription,
      comercio: "JVC",
      comercio_dicho: "JSB",
    }),
    "Pago JSB 80 cada mes",
  );
  assertEquals(suggestion.suscripcion.comercio, "JSB");
  assertEquals(suggestion.suscripcion.comercio_sugerido, "JVC");
});

Deno.test("a recurring confirmation can finish the same expense but a separate action is rejected", async () => {
  const candidate = action("suscripcion", subscription);
  const completed = await bodyFor(
    candidate,
    "Pagué 80 de Claude hoy y es mensual",
  );
  assertEquals(completed.accion, "suscripcion");
  const mixed = await bodyFor(
    candidate,
    "Pago Claude 80 cada mes y gasté 40 en comida",
  );
  assertEquals(mixed.motivo, "mixta");
  assertEquals(mixed.suscripcion, null);
});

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

Deno.test("a budget accepts diario and quincenal periods", async () => {
  for (const periodo of ["diario", "quincenal"] as const) {
    const output = await bodyFor(
      action("presupuesto", { ...budget, periodo }),
      `Presupuesto ${periodo} de 100 en comida`,
    );
    assertEquals(output.presupuesto.periodo, periodo);
  }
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

Deno.test("a debt discards a past due date and future movements collapse to sin_accion", async () => {
  const pastDebt = await bodyFor(
    action("deuda", {
      ...debt,
      contraparte: null,
      fecha_vencimiento: "2026-11-27",
      cuotas: null,
    }),
    "Me deben 75 por la cena de ayer",
  );
  assertEquals(pastDebt.deuda.fecha_vencimiento, null);

  const futureMove = await bodyFor(
    action("movimientos", [{
      tipo: "gasto",
      monto: 50,
      categoria: "Transporte",
      cuenta: null,
      fecha: "2026-11-29",
      nota: null,
      comercio: null,
      comercio_dicho: null,
      dominio_sugerido: null,
      producto: null,
      confianza: 0.9,
    }]),
    "Gasté 50 en taxi mañana",
  );
  assertEquals(futureMove.accion, "ninguna");
  assertEquals(futureMove.motivo, "sin_accion");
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

Deno.test("compra_en_cuotas validates credit card, merchant, product, attached unit and counts", async () => {
  const result = await bodyFor(
    action("compra_en_cuotas", {
      ...creditInstallment,
      categoria: "Comida",
    }),
    "gaste 400.soles en un polo Adidas con tarjeta de crédito a 12 xuotas",
  );
  assertEquals(result.accion, "compra_en_cuotas");
  assertEquals(result.compra_en_cuotas.monto, 400);
  assertEquals(result.compra_en_cuotas.cuotas, 12);
  assertEquals(result.compra_en_cuotas.cuenta, "Visa");
  assertEquals(result.compra_en_cuotas.comercio, "Adidas");
  assertEquals(result.compra_en_cuotas.dominio_sugerido, "adidas.com");
  assertEquals(result.compra_en_cuotas.producto, "Polo");
  assertEquals(result.compra_en_cuotas.categoria, "Comida");
});

Deno.test("compra_en_cuotas drops non-credit accounts and future dates and clears tea when interest free", async () => {
  const result = await bodyFor(
    action("compra_en_cuotas", {
      ...creditInstallment,
      cuenta: "BCP",
      fecha: "2026-12-10",
      sin_intereses: true,
      tea: 24.5,
    }),
    "Compré un polo Adidas a 400 soles con mi tarjeta de crédito a 12 meses sin intereses",
  );
  assertEquals(result.compra_en_cuotas.cuenta, null);
  assertEquals(result.compra_en_cuotas.fecha, null);
  assertEquals(result.compra_en_cuotas.sin_intereses, true);
  assertEquals(result.compra_en_cuotas.tea, null);
});

Deno.test("compra_en_cuotas rejects invalid installment counts", async () => {
  const response = await harness([
    action("compra_en_cuotas", { ...creditInstallment, cuotas: 1 }),
    action("compra_en_cuotas", { ...creditInstallment, cuotas: 121 }),
  ]).request("POST", {
    ...input,
    texto:
      "Compré un polo Adidas a 400 soles con mi tarjeta de crédito a 12 meses",
  });
  assertEquals(response.status, 502);
});
