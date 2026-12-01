import { responseBlocks } from "./blocks.ts";
import {
  functionDeclarations,
  insightRoute,
  parseCall,
  parseRequest,
  parseResults,
} from "./contract.ts";
import { createKipuAgentHandler } from "./index.ts";

function assert(value: unknown): asserts value {
  if (!value) throw new Error("Assertion failed");
}
function equals(actual: unknown, expected: unknown) {
  if (JSON.stringify(actual) !== JSON.stringify(expected)) {
    throw new Error(
      `Expected ${JSON.stringify(expected)}, received ${
        JSON.stringify(actual)
      }`,
    );
  }
}
const request = (question: string) => ({
  pantalla: "analisis",
  fecha_local: "2026-12-09",
  zona_horaria: "America/Lima",
  catalogos: {
    cuentas: [],
    categorias: [],
    comercios: [],
    monedas: ["PEN", "USD"],
    moneda: "PEN",
  },
  conversacion: [{ rol: "usuario", texto: question }],
});
const input = (question: string) => {
  const parsed = parseRequest(request(question));
  assert(parsed);
  return parsed.input;
};
const cut = {
  moneda: "PEN",
  hasta: "2026-12-09",
  hasta_anterior: "2026-11-09",
  actual: 38.5,
  anterior: 50,
  variacion: -11.5,
  proyeccion: 132.61,
};

Deno.test("all five insight tools return reference cards and routable suggestions even without history", () => {
  const context = input("Quiero revisar mis gastos y la tendencia");
  for (
    const [tool, type, data] of [
      ["distribucion_gastos", "comparacion_mensual", {
        cortes: [],
        categorias: [],
        comercios: [],
      }],
      ["oportunidades_ahorro", "oportunidades_ahorro", { oportunidades: [] }],
      ["presupuestos_sugeridos", "presupuestos_sugeridos", {
        sugerencias: [],
        meses_con_datos: [],
      }],
      ["ritmo_mes", "ritmo_mes", { cortes: [], meses: [] }],
      ["tendencia_gastos", "tendencia_mensual", { cortes: [], meses: [] }],
    ] as const
  ) {
    const call = parseCall(tool, {}, context);
    assert(call);
    const results = parseResults([{
      id_llamada: call.id_llamada,
      herramienta: call.herramienta,
      datos: data,
    }], [call]);
    assert(results);
    const blocks = responseBlocks({}, context, results, [], false);
    equals(blocks.map(({ tipo }) => tipo), ["texto", type, "sugerencias"]);
    equals(blocks[1].id_llamada, call.id_llamada);
    const options = blocks[2].opciones;
    assert(
      Array.isArray(options) && options.length === 2 &&
        options.every((option) => insightRoute(option)),
    );
  }
});

Deno.test("deterministic insight routes recognize follow-ups, typos and an optional currency", () => {
  for (
    const [question, name] of [
      ["¿En qué se va mi dniero?", "distribucion_gastos"],
      ["¿Cómo puedo ahorrar más?", "oportunidades_ahorro"],
      ["¿Kómo ahorro más?", "oportunidades_ahorro"],
      ["¿Qué presupuestso me recomendas?", "presupuestos_sugeridos"],
      ["Recomiéndame presupuestos", "presupuestos_sugeridos"],
      ["¿Cómo voy este mez?", "ritmo_mes"],
      ["Tendencia", "tendencia_gastos"],
      ["¿Cuánto gasté en los últimos meses?", "tendencia_gastos"],
      ["Últimos seis meses", "tendencia_gastos"],
    ]
  ) {
    equals(insightRoute(question), { name, args: {} });
    assert(
      functionDeclarations.some((declaration) => declaration.name === name),
    );
  }
  equals(insightRoute("¿Cómo voy este mes en dólares?"), {
    name: "ritmo_mes",
    args: { moneda: "USD" },
  });
  equals(insightRoute("Tendencia en soles"), {
    name: "tendencia_gastos",
    args: { moneda: "PEN" },
  });
  equals(parseCall("tendencia_gastos", {}, input("¿Cómo voy este mes?")), null);
  for (
    const question of [
      "¿Cómo creo un presupuesto para comida?",
      "¿En qué invierto mi dinero?",
      "Gasté 30 en Tambo",
    ]
  ) equals(insightRoute(question), null);
});

Deno.test("insight tool validates arguments, row shape, dates, duplicate months and currency", () => {
  const context = input("¿Cómo voy este mes?");
  const call = parseCall("ritmo_mes", { moneda: "PEN" }, context);
  assert(call);
  equals(parseCall("ritmo_mes", { moneda: "EUR" }, context), null);
  equals(parseCall("ritmo_mes", { periodo: "este_mes" }, context), null);
  const result = (datos: unknown) =>
    parseResults([{
      id_llamada: call.id_llamada,
      herramienta: call.herramienta,
      datos,
    }], [call]);
  const month = { moneda: "PEN", mes: "2026-11", monto: 100 };
  const valid = result({
    cortes: [{ ...cut, ignored: "local" }],
    meses: [month],
  });
  assert(valid);
  assert(!("ignored" in (valid[0].datos.cortes as typeof cut[])[0]));
  equals(valid[0].datos.meses, []);
  equals(result({ cortes: [cut], meses: [{ ...month, moneda: "USD" }] }), null);
  equals(result({ cortes: [cut], meses: [month, month] }), null);
  equals(
    result({ cortes: [{ ...cut, anterior: null }], meses: [month] }),
    null,
  );
  equals(
    result({
      cortes: [{ ...cut, hasta_anterior: "2026-12-10" }],
      meses: [month],
    }),
    null,
  );
  equals(
    result({ cortes: [cut], meses: [{ ...month, mes: "2026-13" }] }),
    null,
  );
  equals(result({ cortes: [cut], meses: [{ ...month, monto: -0.01 }] }), null);
  assert(result({ cortes: [], meses: [] }));
  assert(result({ error: "no_disponible" }));
  const trend = parseCall("tendencia_gastos", {}, input("Últimos meses"));
  assert(trend);
  equals(
    parseResults([{
      id_llamada: trend.id_llamada,
      herramienta: trend.herramienta,
      datos: { cortes: [], meses: [month] },
    }], [trend])?.[0].datos.meses,
    [month],
  );
});

Deno.test("savings and budget validation reject invented shapes and require three months for a suggestion", () => {
  const context = input("Necesito revisar mis gastos");
  const savings = parseCall("oportunidades_ahorro", {}, context);
  const budget = parseCall("presupuestos_sugeridos", {}, context);
  assert(savings && budget);
  const evaluate = (call: NonNullable<typeof savings>, datos: unknown) =>
    parseResults([{
      id_llamada: call.id_llamada,
      herramienta: call.herramienta,
      datos,
    }], [call]);
  const opportunity = {
    moneda: "PEN",
    nombre: "Café",
    tipo: "gastos_hormiga",
    monto: 50,
    ahorro_estimado: 12.5,
    cantidad: 4,
    categoria_id: "cafe",
  };
  assert(evaluate(savings, { oportunidades: [opportunity] }));
  equals(
    evaluate(savings, { oportunidades: [{ ...opportunity, cantidad: 3 }] }),
    null,
  );
  equals(
    evaluate(savings, {
      oportunidades: [{ ...opportunity, ahorro_estimado: 60 }],
    }),
    null,
  );
  const suggested = {
    moneda: "USD",
    id: "cafe",
    nombre: "Café",
    promedio: 27.82,
    sugerido: 30,
  };
  assert(
    evaluate(budget, {
      sugerencias: [suggested],
      meses_con_datos: [{ moneda: "USD", meses: 3 }],
    }),
  );
  equals(
    evaluate(budget, {
      sugerencias: [suggested],
      meses_con_datos: [{ moneda: "USD", meses: 1 }],
    }),
    null,
  );
  equals(
    evaluate(budget, {
      sugerencias: [{ ...suggested, nombre: "x".repeat(121) }],
      meses_con_datos: [],
    }),
    null,
  );
});

Deno.test("pace hides empty currencies and keeps the T10 reference usable without passing its trend to the model", () => {
  const context = input("¿Cómo voy este mes?");
  const call = parseCall("ritmo_mes", {}, context);
  assert(call);
  const actual = {
    ...cut,
    hasta: "2026-12-03",
    hasta_anterior: "2026-11-03",
    proyeccion: null,
  };
  const parsed = parseResults([{
    id_llamada: call.id_llamada,
    herramienta: call.herramienta,
    datos: {
      cortes: [actual, {
        ...actual,
        moneda: "USD",
        actual: 0,
        anterior: null,
        variacion: null,
      }],
      meses: [{ mes: "2026-09", moneda: "USD", monto: 999 }],
    },
  }], [call]);
  assert(parsed);
  equals(parsed[0].datos, { cortes: [actual], meses: [] });
  const blocks = responseBlocks({}, context, parsed, [], false);
  assert(String(blocks[0].texto).includes("disponible desde el día 7"));
  equals(blocks[1].tipo, "tendencia_mensual");
});

Deno.test("insight blocks use phone references and accept only grounded advice with the matching currency", () => {
  const context = input("¿Cómo voy este mes si planeaba gastar 999?");
  const call = parseCall("ritmo_mes", {}, context);
  assert(call);
  const results = parseResults([{
    id_llamada: call.id_llamada,
    herramienta: call.herramienta,
    datos: { cortes: [cut], meses: [] },
  }], [call]);
  assert(results);
  const advice = "Revisa el gasto de S/ 38.50. Anota tus próximos pagos.";
  const produce = (texto: string) =>
    responseBlocks(
      {
        bloques: [
          { tipo: "texto", texto },
          { tipo: "propuesta_accion", accion: "presupuesto" },
          { tipo: "tendencia_mensual", id_llamada: "inventado" },
        ],
      },
      context,
      results,
      [],
      true,
    );
  const valid = produce(advice);
  equals(valid[0].texto, advice);
  equals(valid[1], {
    tipo: "ritmo_mes",
    id_llamada: call.id_llamada,
    enlace: "analysis",
  });
  equals(valid[2].tipo, "sugerencias");
  equals(valid.length, 3);
  for (
    const invalid of [
      "Revisa el gasto de USD 38.50. Anota tus próximos pagos.",
      "Revisa el gasto de S/ 999. Anota tus próximos pagos.",
      "Revisa el gasto de S/ 38.50. Invierte en bitcoin.",
    ]
  ) assert(produce(invalid)[0].texto !== invalid);
});

Deno.test("direct insight asks the phone before Gemini and keeps grounded text and cards", async () => {
  const requests: Record<string, unknown>[] = [];
  const quotas: string[] = [];
  const handler = createKipuAgentHandler({
    authenticate: () => Promise.resolve("owner"),
    canUseProvider: () => true,
    key: "mock",
    model: "mock",
    articles: [],
    turnSecret: "Insight tests " + "X".repeat(32),
    consumeTurn: () => Promise.resolve(true),
    quota: (_owner, action) => {
      quotas.push(action);
      return Promise.resolve({
        code: null,
        used: 1,
        limit: 20,
        reset_on: "2027-01-01",
      });
    },
    fetchImpl: (_url, init) => {
      requests.push(JSON.parse(String(init?.body)));
      return Promise.resolve(Response.json({
        candidates: [{
          content: {
            parts: [{
              text: JSON.stringify({
                bloques: [{
                  tipo: "texto",
                  texto:
                    "Revisa el costo de S/ 40. Anota qué pagos quieres mantener.",
                }],
              }),
            }],
          },
        }],
      }));
    },
  });
  const post = (ronda?: object) =>
    handler(
      new Request("https://kipu.example/kipu-agent", {
        method: "POST",
        headers: {
          "authorization": "Bearer owner",
          "content-type": "application/json",
          "x-kipu-ai-consent": "true",
        },
        body: JSON.stringify({
          ...request("¿Cómo puedo ahorrar más?"),
          ...(ronda && { ronda }),
        }),
      }),
    );
  const first = await (await post()).json();
  equals(first.tipo, "herramientas");
  equals(first.llamadas[0].herramienta, "oportunidades_ahorro");
  equals(requests.length, 0);
  const { id_llamada, herramienta } = first.llamadas[0];
  const final = await (await post({
    turn_token: first.turn_token,
    resultados: [{
      id_llamada,
      herramienta,
      datos: {
        oportunidades: [{
          tipo: "recurrente",
          nombre: "Internet",
          moneda: "PEN",
          monto: 40,
          ahorro_estimado: 10,
          cantidad: null,
          categoria_id: null,
        }],
      },
    }],
  })).json();
  equals(quotas, ["consume", "retry"]);
  equals(requests.length, 1);
  assert(JSON.stringify(requests[0]).includes("resultado_herramienta"));
  equals(
    final.bloques[0].texto,
    "Revisa el costo de S/ 40. Anota qué pagos quieres mantener.",
  );
  equals(final.bloques[1], { tipo: "oportunidades_ahorro", id_llamada });
});
