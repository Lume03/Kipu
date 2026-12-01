import { goalProjectionRoute, projectionTool } from "./goal_projection.ts";
import { createKipuAgentHandler } from "./index.ts";

function equals(actual: unknown, expected: unknown) {
  if (JSON.stringify(actual) !== JSON.stringify(expected)) {
    throw new Error(
      `Expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`,
    );
  }
}

Deno.test("goal projection extracts calendar deadlines and monthly amounts in minor units", () => {
  const today = "2026-11-30";
  equals(
    goalProjectionRoute(
      "¿Cuándo llego a mi meta si ahorro S/ 200 al mes?",
      today,
    )?.args,
    {
      aporte_menor: 20_000,
      moneda: "PEN",
    },
  );
  equals(
    goalProjectionRoute(
      "¿Cuánto debo ahorrar para llegar a mi meta de viaje en junio?",
      today,
    )?.args,
    {
      texto: "viaje",
      fecha_objetivo: "2027-06-30",
    },
  );
  equals(
    goalProjectionRoute(
      "¿Cuándo alcanzo mi meta de viaje aportando USD 1.200,50 mensualmente?",
      today,
    )?.args,
    {
      texto: "viaje",
      aporte_menor: 120_050,
      moneda: "USD",
    },
  );
  equals(
    goalProjectionRoute(
      "¿Cuánto necesito ahorrar para llegar a mi meta para el 10/4/2027?",
      today,
    )?.args,
    {
      fecha_objetivo: "2027-04-10",
    },
  );
});

Deno.test("goal projection leaves invalid and conflicting inputs for local guidance", () => {
  const today = "2026-11-30";
  equals(
    goalProjectionRoute(
      "¿Cuándo llego a mi meta si ahorro S/ -200 al mes?",
      today,
    )?.args,
    { moneda: "PEN" },
  );
  equals(
    goalProjectionRoute(
      "¿Cuánto debo ahorrar para llegar a mi meta el próximo mes?",
      today,
    )?.args.fecha_objetivo,
    undefined,
  );
  equals(
    goalProjectionRoute(
      "¿Cuánto debo ahorrar para llegar a mi meta en 2027-02-30?",
      today,
    )?.args,
    {},
  );
  equals(
    goalProjectionRoute(
      "¿Cuándo llego a mi meta en junio si ahorro S/ 20 al mes?",
      today,
    )?.args,
    {},
  );
  equals(
    goalProjectionRoute("Aporta 50 soles a mi meta de viaje", today),
    null,
  );
  equals(goalProjectionRoute("¿Cómo va mi meta de viaje?", today), null);
});

Deno.test("goal projection accepts an empty acknowledgment and returns a local card without calling the model", async () => {
  let providerCalls = 0;
  const handler = createKipuAgentHandler({
    authenticate: () => Promise.resolve("owner"),
    canUseProvider: () => true,
    key: "test",
    model: "test",
    turnSecret: "X".repeat(32),
    articles: [],
    consumeTurn: () => Promise.resolve(true),
    quota: () =>
      Promise.resolve({
        code: null,
        used: 1,
        limit: 20,
        reset_on: "2026-12-01",
      }),
    fetchImpl: () => {
      providerCalls++;
      throw new Error("Projection should not use the provider");
    },
  });
  const request = (extra: object = {}) =>
    handler(
      new Request("https://kipu.example/kipu-agent", {
        method: "POST",
        headers: {
          authorization: "Bearer token",
          "content-type": "application/json",
          "x-kipu-ai-consent": "true",
        },
        body: JSON.stringify({
          conversacion: [{
            rol: "usuario",
            texto: "¿Cuándo llego a mi meta si ahorro S/ 200 al mes?",
          }],
          pantalla: "dinero",
          fecha_local: "2026-11-30",
          zona_horaria: "America/Lima",
          catalogos: {
            cuentas: [],
            categorias: [],
            comercios: [],
            monedas: ["PEN", "USD"],
          },
          ...extra,
        }),
      }),
    );
  const initial = await request();
  equals(initial.status, 200);
  const calls = await initial.json();
  equals(calls.tipo, "herramientas");
  const { id_llamada, herramienta, argumentos } = calls.llamadas[0];
  equals(herramienta, projectionTool);
  equals(argumentos, { aporte_menor: 20_000, moneda: "PEN" });
  const followUp = (datos: object) =>
    request({
      ronda: {
        turn_token: calls.turn_token,
        resultados: [{ id_llamada, herramienta, datos }],
      },
    });
  equals((await followUp({ ahorrado_menor: 20_000 })).status, 400);
  const response = await followUp({});
  equals(response.status, 200);
  equals((await response.json()).bloques, [{
    tipo: projectionTool,
    id_llamada,
  }]);
  equals(providerCalls, 0);
});
