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
    "Gasto del mes al día, comparación al mismo día del mes anterior y proyección. Incluye tendencia de seis meses.",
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
  tendencia_mensual: "ritmo_mes",
} as const satisfies Record<string, InsightTool>;

const blockFor: Record<InsightTool, keyof typeof insightBlocks> = {
  distribucion_gastos: "comparacion_mensual",
  oportunidades_ahorro: "oportunidades_ahorro",
  presupuestos_sugeridos: "presupuestos_sugeridos",
  ritmo_mes: "tendencia_mensual",
};

const questions: Record<InsightTool, RegExp> = {
  distribucion_gastos:
    /^(?:en que se (?:me )?va (?:mi|el) (?:dinero|plata)|en que (?:gasto|estoy gastando) (?:mi )?(?:dinero|plata)|en que se va mi gasto)(?: este mes)?$/,
  oportunidades_ahorro:
    /^(?:como (?:puedo |podria )?(?:ahorro|ahorrar) mas|como ahorrar|(?:dame )?consejos? (?:de|para) ahorro|(?:dame )?consejos? para ahorrar)$/,
  presupuestos_sugeridos:
    /^(?:que presupuestos? me recomiendas|(?:recomiendame|sugiereme) (?:un |unos |mis )?presupuestos?|(?:ver |dame )?presupuestos? sugeridos?)$/,
  ritmo_mes:
    /^(?:como (?:voy|va mi gasto|van mis gastos) este mes|(?:ver |dame )?(?:el )?ritmo (?:del|de este) mes|cuanto llevo gastado este mes)$/,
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
];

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
  "Para consejo de gastos y presupuesto, consulta la herramienta adecuada: en qué se va mi dinero → distribucion_gastos, cómo ahorrar más → oportunidades_ahorro, qué presupuestos recomiendas → presupuestos_sugeridos, cómo voy este mes → ritmo_mes. Omite moneda salvo que el usuario pida una.",
  "Cuando recibas una de esas herramientas, redacta 2 o 3 acciones concretas y cálidas en español de Perú como oraciones dentro de un único bloque texto. Si faltan datos, sugiere pasos acordes con lo disponible.",
  "Si mencionas una cifra, cópiala literalmente de esos resultados con su moneda cuando corresponda. Conserva sol y dólar separados. Las estimaciones son orientativas, se pueden superponer y nunca se suman. Expresa los porcentajes solo en la tarjeta. No recomiendes inversiones, créditos, cuentas de terceros ni productos externos.",
  "Las tarjetas son comparacion_mensual, oportunidades_ahorro, presupuestos_sugeridos y tendencia_mensual respectivamente. Usa el id_llamada real. El teléfono muestra los montos, gráficos y el botón para revisar un borrador de presupuesto. Para las recomendaciones no añadas propuestas ni enlaces.",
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
    meses: [12, { moneda: currency, mes: month, monto: nullable(unsigned) }],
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
      texto: !primary.datos.error && advice.length >= 2
        ? advice.join(" ")
        : insightFallback(primary),
    },
    ...[...results.values()].map(({ herramienta, id_llamada }) => ({
      tipo: blockFor[herramienta],
      id_llamada,
      ...((herramienta === "ritmo_mes" ||
        herramienta === "distribucion_gastos") &&
        { enlace: "analysis" }),
    })),
    { tipo: "sugerencias", opciones: suggestions[primary.herramienta] },
  ];
}

function insightFallback(result: InsightResult): string {
  if (result.datos.error) {
    return "No pude consultar tus datos en Kipu. Inténtalo de nuevo en un momento.";
  }
  switch (result.herramienta) {
    case "distribucion_gastos":
      return hasRows(result, "categorias")
        ? "Empieza por la categoría donde más gastaste y revisa en qué comercios puedes espaciar tus compras. Mira qué categoría subió y elige un gasto que puedas ajustar esta semana."
        : "Registra tus próximos gastos y elige una categoría para cada uno. Añade el comercio cuando lo recuerdes para comparar dónde compras más.";
    case "oportunidades_ahorro": {
      const rows = Array.isArray(result.datos.oportunidades)
        ? result.datos.oportunidades
        : [];
      const tips: string[] = [];
      if (rows.some((row) => row.tipo === "recurrente")) {
        tips.push(
          "Revisa qué pagos recurrentes sigues usando antes del próximo cobro.",
        );
      }
      if (rows.some((row) => row.tipo === "aumento_categoria")) {
        tips.push("Elige una categoría que subió y ponle un límite semanal.");
      }
      if (rows.some((row) => row.tipo === "gastos_hormiga")) {
        tips.push("Prueba espaciar las compras pequeñas que más se repiten.");
      }
      if (!tips.length) {
        tips.push(
          "Anota tus compras pequeñas para identificar cuáles se repiten.",
        );
      }
      if (tips.length < 2) {
        tips.push("Vuelve a revisar tus gastos cuando cierre el mes.");
      }
      return tips.join(" ");
    }
    case "presupuestos_sugeridos":
      return hasRows(result, "sugerencias")
        ? "Empieza por una categoría que te interese ordenar y revisa el límite sugerido. Ajusta el borrador según los gastos que esperas este mes."
        : "Revisa los límites que ya tengas activos. Sigue registrando tus gastos por categoría para que Kipu pueda sugerirte límites con tu historial.";
    default:
      return hasRows(result, "cortes")
        ? "Revisa lo que llevas gastado y anota los pagos que aún faltan este mes. Elige una categoría donde puedas ajustar las próximas compras."
        : "Registra el próximo gasto para seguir tu ritmo del mes. Anota también los pagos pendientes para anticipar lo que te queda por gastar.";
  }
}

function hasRows(result: ToolResult, key: string): boolean {
  const rows = result.datos[key];
  return Array.isArray(rows) && rows.length > 0;
}

export const unsafeInsightAdvice = (value: string) =>
  /\b(?:invierte|invertir|inversiones?|criptomonedas?|bitcoin|etfs?|contrata|contratar|prestamo|prestamos|refinancia|broker|acciones de bolsa|compra acciones)\b/
    .test(labelWords(value));
