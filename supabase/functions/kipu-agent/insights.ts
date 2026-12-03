import {
  cleanLabel,
  date,
  labelWords,
  money,
  record,
} from "../_shared/movement-ai.ts";
import type { Call, ToolResult } from "./contract.ts";

const currencies = ["PEN", "USD"] as const;
const currency = (value: unknown) => currencies.some((code) => code === value);
const tool = (description: string) => ({
  description,
  properties: { moneda: { type: "STRING", enum: currencies } },
  required: [],
});

export const insightTools = {
  distribucion_gastos: tool(
    "Distribución del gasto por categoría y comercio, con el mismo corte del mes anterior.",
  ),
  oportunidades_ahorro: tool(
    "Gastos recurrentes, aumentos de categoría y gastos hormiga con estimaciones de ahorro mensual.",
  ),
  presupuestos_sugeridos: tool(
    "Presupuestos mensuales sugeridos desde tres meses cerrados, excluyendo categorías cubiertas.",
  ),
  ritmo_mes: tool(
    "Gasto del mes al día, comparación al mismo día del mes anterior y proyección disponible desde el día 7.",
  ),
  tendencia_gastos: tool(
    "Totales de gasto de los últimos seis meses. Úsala solo si se pide la tendencia o los últimos meses.",
  ),
};

export type InsightTool = keyof typeof insightTools;
export const isInsightTool = (name: string): name is InsightTool =>
  Object.hasOwn(insightTools, name);
type InsightResult = ToolResult & { herramienta: InsightTool };
export const isInsightResult = (result: ToolResult): result is InsightResult =>
  isInsightTool(result.herramienta);

export const insightBlocks = {
  comparacion_mensual: "distribucion_gastos",
  oportunidades_ahorro: "oportunidades_ahorro",
  presupuestos_sugeridos: "presupuestos_sugeridos",
  ritmo_mes: "ritmo_mes",
  tendencia_mensual: "tendencia_gastos",
} as const satisfies Record<string, InsightTool>;

const blockFor: Record<InsightTool, keyof typeof insightBlocks> = {
  distribucion_gastos: "comparacion_mensual",
  oportunidades_ahorro: "oportunidades_ahorro",
  presupuestos_sugeridos: "presupuestos_sugeridos",
  ritmo_mes: "ritmo_mes",
  tendencia_gastos: "tendencia_mensual",
};

const questions: Record<InsightTool, RegExp> = {
  distribucion_gastos:
    /^(?:en que se (?:me )?va (?:mi|el) (?:dinero|plata)|en que (?:gasto|estoy gastando) (?:mi )?(?:dinero|plata)|en que se va mi gasto)(?: este mes)?$/,
  oportunidades_ahorro:
    /^(?:como (?:puedo |podria )?(?:ahorro|ahorrar)(?: mas)?|en que gasto de mas|(?:dame )?consejos? (?:de|para) ahorro|(?:dame )?consejos? para ahorrar)$/,
  presupuestos_sugeridos:
    /^(?:que presupuestos? me recomiendas|(?:recomiendame|sugiereme) (?:un |unos |mis )?presupuestos?|(?:ver |dame )?presupuestos? sugeridos?)$/,
  ritmo_mes:
    /^(?:como (?:voy|va mi gasto|van mis gastos) este mes|(?:ver |dame )?(?:el )?ritmo (?:del|de este) mes|cuanto llevo gastado este mes)$/,
  tendencia_gastos:
    /^(?:(?:ver |dame |muestrame )?(?:la |mi )?tendencia(?: (?:mensual|de (?:mis )?gastos))?(?: de los ultimos (?:seis |6 )?meses)?|(?:(?:mis )?gastos? (?:en|de) (?:los )?|como (?:voy|me fue) en los |cuanto (?:gaste|he gastado) en los )?ultimos (?:seis |6 )?meses)$/,
};
const vocabulary = [
  "como",
  "este",
  "dinero",
  "plata",
  "gasto",
  "gastado",
  "gastando",
  "puedo",
  "podria",
  "ahorrar",
  "ahorro",
  "presupuesto",
  "recomiendas",
  "recomiendame",
  "sugiereme",
  "sugeridos",
  "ritmo",
  "tendencia",
  "ultimos",
];

export const requestsExpenseTrend = (question: string) =>
  /\b(?:tendencia|ultimos (?:\w+ )?meses)\b/.test(labelWords(question));

export function insightQuestion(
  question: string,
  normalize: (word: string, vocabulary: readonly string[]) => string,
): { name: InsightTool; args: { moneda?: typeof currencies[number] } } | null {
  const words = labelWords(question);
  const coin = / en (soles|dolares|pen|usd)$/.exec(words);
  const phrase = coin ? words.slice(0, coin.index) : words;
  const normalized = phrase.split(" ").map((word) =>
    word === "mez" ? "mes" : normalize(word, vocabulary)
  ).join(" ");
  for (const [name, pattern] of Object.entries(questions)) {
    if (pattern.test(phrase) || pattern.test(normalized)) {
      return {
        name: name as InsightTool,
        args: coin ? { moneda: /soles|pen/.test(coin[1]) ? "PEN" : "USD" } : {},
      };
    }
  }
  return null;
}

export const insightInstruction = [
  "Para consejo de gastos y presupuesto, consulta la herramienta adecuada: en qué se va mi dinero → distribucion_gastos, cómo ahorrar más → oportunidades_ahorro, qué presupuestos recomiendas → presupuestos_sugeridos, cómo voy este mes → ritmo_mes, tendencia o últimos meses → tendencia_gastos. Omite moneda salvo que el usuario pida una.",
  "Redacta dos oraciones breves en español de Perú que complementen la tarjeta. Para ritmo_mes usa solo el mes actual al corte y el mes anterior al mismo corte si anterior está presente. Si proyeccion es null y el corte es anterior al día 7, la tarjeta indica cuándo estará disponible. Para tendencia_gastos, aclara que el mes actual está al día. Para distribucion_gastos, compara solo los cortes y comenta las filas Por categoría y Por comercio según los datos disponibles.",
  "Para ahorro, habla de compras pequeñas que se repiten y de pagos que la persona puede revisar. Usa ejemplos concretos respaldados por los datos y un consejo fácil de probar.",
  "Si mencionas una cifra, cópiala literalmente de esos resultados con su moneda cuando corresponda. Conserva sol y dólar separados. Las estimaciones son orientativas, se pueden superponer y nunca se suman. Expresa los porcentajes solo en la tarjeta. No recomiendes inversiones, créditos, cuentas de terceros ni productos externos.",
  "Las tarjetas son comparacion_mensual, oportunidades_ahorro, presupuestos_sugeridos, ritmo_mes y tendencia_mensual respectivamente. Usa el id_llamada real. El teléfono muestra los montos y permite proponer un presupuesto dentro de la sugerencia. Para las recomendaciones no añadas propuestas ni enlaces.",
].join("\n");

type Validator = (value: unknown) => boolean;
type Shape = Record<string, Validator>;
const label = (value: unknown) =>
  typeof value === "string" &&
  [...value].length <= 120 && cleanLabel(value, 120) === value;
const id = (value: unknown) =>
  typeof value === "string" &&
  /^[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,99}$/.test(value);
const unsigned = (value: unknown) =>
  value === 0 || (value !== null && money(value));
const signed = (value: unknown) =>
  typeof value === "number" && unsigned(Math.abs(value));
const nullable = (check: Validator): Validator => (value) =>
  value === null || check(value);
const integer = (min: number, max: number): Validator => (value) =>
  typeof value === "number" && Number.isInteger(value) && value >= min &&
  value <= max;
const month = (value: unknown) =>
  typeof value === "string" && /^\d{4}-(0[1-9]|1[0-2])$/.test(value);
const pace = {
  moneda: currency,
  hasta: date,
  hasta_anterior: date,
  actual: unsigned,
  anterior: nullable(unsigned),
  variacion: nullable(signed),
  proyeccion: nullable(unsigned),
};
const comparison = {
  moneda: currency,
  id,
  nombre: label,
  actual: unsigned,
  anterior: nullable(unsigned),
  variacion: nullable(signed),
  participacion_pct: nullable(integer(0, 100)),
};
const opportunityTypes = ["recurrente", "aumento_categoria", "gastos_hormiga"];
const trendMonths: [number, Shape] = [12, {
  moneda: currency,
  mes: month,
  monto: nullable(unsigned),
}];
const shapes: Record<InsightTool, Record<string, [number, Shape]>> = {
  distribucion_gastos: {
    cortes: [2, pace],
    categorias: [12, comparison],
    comercios: [12, comparison],
  },
  oportunidades_ahorro: {
    oportunidades: [12, {
      moneda: currency,
      nombre: label,
      tipo: (value) => opportunityTypes.some((type) => type === value),
      monto: unsigned,
      ahorro_estimado: nullable(unsigned),
      cantidad: nullable(integer(4, Number.MAX_SAFE_INTEGER)),
      categoria_id: nullable(id),
    }],
  },
  presupuestos_sugeridos: {
    sugerencias: [10, {
      moneda: currency,
      id,
      nombre: label,
      promedio: (value) => value !== null && money(value),
      sugerido: (value) => value !== null && money(value),
    }],
    meses_con_datos: [2, { moneda: currency, meses: integer(0, 3) }],
  },
  ritmo_mes: {
    cortes: [2, pace],
    meses: trendMonths,
  },
  tendencia_gastos: {
    cortes: [0, pace],
    meses: trendMonths,
  },
};

export function parseInsightResult(
  name: InsightTool,
  data: Record<string, unknown>,
  args: Call["argumentos"],
): Record<string, unknown> | null {
  const shape = shapes[name];
  if (Object.keys(data).some((key) => !Object.hasOwn(shape, key))) return null;
  const clean: Record<string, Record<string, unknown>[]> = {};
  for (const [key, [limit, fields]] of Object.entries(shape)) {
    const rows = data[key];
    if (!Array.isArray(rows) || rows.length > limit) return null;
    const result: Record<string, unknown>[] = [];
    const seen = new Set<string>();
    for (const row of rows) {
      if (
        !record(row) ||
        (args.moneda !== undefined && args.moneda !== row.moneda)
      ) return null;
      const entries = Object.entries(fields);
      if (!entries.every(([field, check]) => check(row[field]))) return null;
      if (key === "oportunidades") {
        if ((row.tipo === "gastos_hormiga") !== (row.cantidad !== null)) {
          return null;
        }
        if (
          row.ahorro_estimado !== null &&
          Number(row.ahorro_estimado) > Number(row.monto)
        ) return null;
      } else {
        const identity = JSON.stringify([row.moneda, row.id ?? row.mes]);
        if (seen.has(identity)) return null;
        seen.add(identity);
      }
      if (
        key === "cortes" && (String(row.hasta_anterior) >= String(row.hasta))
      ) return null;
      if (
        key === "sugerencias" && Number(row.sugerido) < Number(row.promedio)
      ) return null;
      if (
        (key === "cortes" || key === "categorias" || key === "comercios") &&
        (row.anterior === null) !== (row.variacion === null)
      ) return null;
      result.push(
        Object.fromEntries(entries.map(([field]) => [field, row[field]])),
      );
    }
    clean[key] = result;
  }
  if (
    name === "presupuestos_sugeridos" &&
    clean.sugerencias.some((row) =>
      !clean.meses_con_datos.some((history) =>
        history.moneda === row.moneda && history.meses === 3
      )
    )
  ) return null;
  // T10 phones also send their monthly series with ritmo_mes. Only the time
  // window that was requested reaches the model.
  if (name === "ritmo_mes") clean.meses = [];
  if (name === "ritmo_mes" || name === "distribucion_gastos") {
    clean.cortes = clean.cortes.filter((cut) =>
      Number(cut.actual) > 0 || Number(cut.anterior) > 0
    );
  }
  if (name === "distribucion_gastos") {
    const displayedCurrencies = new Set(clean.cortes.map((cut) => cut.moneda));
    for (const cut of clean.cortes) cut.proyeccion = null;
    clean.categorias = clean.categorias.filter((row) =>
      displayedCurrencies.has(row.moneda)
    );
    clean.comercios = clean.comercios.filter((row) =>
      displayedCurrencies.has(row.moneda)
    );
  }
  return clean;
}

const suggestions: Record<InsightTool, string[]> = {
  distribucion_gastos: ["¿Cómo ahorro más?", "Recomiéndame presupuestos"],
  oportunidades_ahorro: [
    "Recomiéndame presupuestos",
    "¿En qué se va mi dinero?",
  ],
  presupuestos_sugeridos: ["¿Cómo ahorro más?", "¿Cómo voy este mes?"],
  ritmo_mes: ["¿En qué se va mi dinero?", "¿Cómo ahorro más?"],
  tendencia_gastos: ["¿Cómo voy este mes?", "¿En qué se va mi dinero?"],
};

export function insightResponseBlocks(
  [primary, ...others]: [InsightResult, ...InsightResult[]],
  advice: string[],
) {
  const results = new Map<InsightTool, InsightResult>();
  for (const result of [primary, ...others]) {
    if (!result.datos.error && !results.has(result.herramienta)) {
      results.set(result.herramienta, result);
    }
  }
  return [
    {
      tipo: "texto",
      texto: !primary.datos.error && advice.length >= 2 && !budgetNeedsHistory(primary)
        ? advice.join(" ")
        : insightFallback(primary),
    },
    ...[...results.values()].map((
      { herramienta, id_llamada, legacyPaceCard },
    ) => ({
      tipo: legacyPaceCard ? "tendencia_mensual" : blockFor[herramienta],
      id_llamada,
      ...((herramienta === "ritmo_mes" || herramienta === "tendencia_gastos" ||
        herramienta === "distribucion_gastos") &&
        { enlace: "analysis" }),
    })),
    { tipo: "sugerencias", opciones: suggestions[primary.herramienta] },
  ];
}

export function budgetNeedsHistory(result: InsightResult): boolean {
  return result.herramienta === "presupuestos_sugeridos" &&
    !hasRows(result, "sugerencias") &&
    (!Array.isArray(result.datos.meses_con_datos) ||
      !result.datos.meses_con_datos.some(({ meses }) => meses === 3));
}

function insightFallback(result: InsightResult): string {
  if (result.datos.error) {
    return "Me costó cargar tus datos. ¿Lo intentamos de nuevo en un ratito?";
  }
  switch (result.herramienta) {
    case "distribucion_gastos":
      return hasRows(result, "categorias")
        ? "Revisa las categorías y comercios con más gasto. Elige una compra que puedas espaciar esta semana."
        : "Registra tus próximos gastos y elige una categoría para cada uno. Añade el comercio cuando lo recuerdes para comparar dónde compras más.";
    case "oportunidades_ahorro": {
      const rows = Array.isArray(result.datos.oportunidades)
        ? result.datos.oportunidades
        : [];
      const tips: string[] = [];
      if (rows.some((row) => row.tipo === "recurrente")) {
        tips.push(
          "Antes del próximo cobro, fíjate si todavía usas todo lo que pagas cada mes.",
        );
      }
      if (rows.some((row) => row.tipo === "aumento_categoria")) {
        tips.push("Si quieres empezar por algo, ponle un límite semanal a una categoría en la que gastaste más.");
      }
      if (rows.some((row) => row.tipo === "gastos_hormiga")) {
        tips.push("Prueba dejar pasar unos días entre esas compras chiquitas que haces seguido.");
      }
      if (!tips.length) {
        tips.push(
          "Prueba anotar tus compras chiquitas. Así podrás ver cuáles se repiten.",
        );
      }
      if (tips.length < 2) {
        tips.push("Vuelve a revisar tus gastos cuando cierre el mes.");
      }
      return tips.join(" ");
    }
    case "presupuestos_sugeridos":
      if (budgetNeedsHistory(result)) {
        return "Aún me falta un poco de historial para sugerirte montos. Con tres meses completos de gastos te puedo dar ideas. Mientras tanto, dime cuánto quieres gastar en algo y te armo el límite 😉";
      }
      return hasRows(result, "sugerencias")
        ? "Elige un gasto que quieras ordenar y dale una mirada al límite que te sugiero. Puedes ajustarlo a lo que esperas gastar este mes."
        : "Por ahora no tengo un límite para sugerirte. Si quieres, dime cuánto quieres gastar y en qué, y te armo uno.";
    case "ritmo_mes": {
      const cut = Array.isArray(result.datos.cortes)
        ? result.datos.cortes[0]
        : null;
      if (!cut) {
        return "Registra el próximo gasto para seguir tu ritmo del mes.";
      }
      return Number(String(cut.hasta).slice(-2)) < 7
        ? "Ya puedes revisar cuánto llevas gastado. La proyección estará disponible desde el día 7."
        : "Revisa lo que llevas gastado y anota los pagos que aún faltan este mes.";
    }
    case "tendencia_gastos":
      return hasRows(result, "meses")
        ? "Revisa cómo cambió tu gasto entre meses. El mes actual muestra lo que llevas gastado hasta hoy."
        : "Registra tus próximos gastos para consultar su evolución mensual.";
  }
}

function hasRows(result: ToolResult, key: string): boolean {
  const rows = result.datos[key];
  return Array.isArray(rows) && rows.length > 0;
}

export const unsafeInsightAdvice = (value: string) =>
  /\b(?:invierte|invertir|inversiones?|criptomonedas?|bitcoin|etfs?|contrata|contratar|prestamo|prestamos|refinancia|broker|acciones de bolsa|compra acciones)\b/
    .test(labelWords(value));
