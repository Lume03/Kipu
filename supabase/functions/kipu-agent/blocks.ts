import { actionSchema, kinds, validateAction } from "../_shared/action-ai.ts";
import {
  InvalidModelOutput,
  labelWords,
  movementSchema,
  record,
} from "../_shared/movement-ai.ts";
import {
  actionInput,
  availableMoneyQuestion,
  balanceInventory,
  budgetChipCategory,
  compoundExpenseQuestion,
  expectedPaymentQuestion,
  expenseRanking,
  movementQuestion,
  id,
  includes,
  type Input,
  namedBalanceQuestion,
  namedBudgetQuestion,
  namedGoalRemaining,
  type PhoneTool,
  positive,
  text,
  type ToolResult,
} from "./contract.ts";
import { budgetIntent, budgetMerchantScope, budgetRequest } from "./budget.ts";
import { type Article } from "./help.ts";
import {
  insightBlocks,
  insightResponseBlocks,
  isInsightResult,
  unsafeInsightAdvice,
} from "./insights.ts";
import { allowedRoute } from "./routes.ts";

export const dataBlocks = {
  ...insightBlocks,
  productos: "productos",
  resumen_gastos: "resumen_gastos",
  saldos: "saldos",
  lista_movimientos: "buscar_movimientos",
  proximos_pagos: "proximos_pagos",
  suscripciones: "suscripciones",
  metas: "metas",
  presupuestos: "presupuestos",
  deudas: "deudas",
  flujo: "flujo",
} satisfies Record<string, PhoneTool>;

const existingActions = {
  anular_movimiento: ["movimiento_id"],
  recategorizar_movimiento: ["movimiento_id", "categoria_id"],
  aportar_meta: ["meta_id", "monto"],
  pagar_tarjeta: ["tarjeta_id"],
  resolver_pago_esperado: ["pago_id"],
  archivar_meta: ["meta_id"],
  eliminar_meta_vacia: ["meta_id"],
  cerrar_presupuesto: ["presupuesto_id"],
} as const;

const proposalLabels: Record<
  typeof kinds[number] | keyof typeof existingActions,
  string
> = {
  movimientos: "Registrar movimientos",
  transferencia: "Revisar transferencia o pago de tarjeta",
  meta: "Crear meta",
  presupuesto: "Crear presupuesto",
  deuda: "Registrar deuda",
  suscripcion: "Registrar suscripción",
  compra_en_cuotas: "Registrar compra en cuotas",
  anular_movimiento: "Anular movimiento",
  recategorizar_movimiento: "Cambiar categoría del movimiento",
  aportar_meta: "Aportar a la meta",
  pagar_tarjeta: "Pagar tarjeta",
  resolver_pago_esperado: "Marcar pago esperado como resuelto",
  archivar_meta: "Archivar meta",
  eliminar_meta_vacia: "Eliminar meta vacía",
  cerrar_presupuesto: "Cerrar presupuesto",
};

type Block = Record<string, unknown> & { tipo: string };
const segmenter = new Intl.Segmenter("es-PE", { granularity: "sentence" });
export const proposalReviewText =
  "Ya te dejé la propuesta lista. Dale una mirada y confirma si todo está bien.";

function plainText(value: unknown) {
  return typeof value === "string"
    ? value.replace(/\*\*|__/g, "")
      .replace(/^[ \t]*(?:(?:#{1,6}|[-+*]|\d+[.)])[ \t]+)+/gm, "")
      .replace(/[ \t]*\r?\n[ \t]*/g, " ").trim()
    : value;
}

function withRows(result: ToolResult, key: string): Record<string, unknown>[] {
  // Phone rows have already been projected by the corresponding result schema.
  const rows = result.datos[key];
  return Array.isArray(rows) ? rows : [];
}

function hasResultId(
  results: ToolResult[],
  tool: PhoneTool,
  rows: string,
  candidate: unknown,
  filter: (row: Record<string, unknown>) => boolean = () => true,
) {
  return id(candidate) &&
    results.some((result) =>
      result.herramienta === tool &&
      withRows(result, rows).some((row) => row.id === candidate && filter(row))
    );
}

function existingProposal(block: Block, input: Input, results: ToolResult[]) {
  const accion = block.accion as keyof typeof existingActions;
  const optionalFields = accion === "aportar_meta"
    ? ["cuenta_id"]
    : accion === "pagar_tarjeta"
    ? ["monto", "cuenta_origen_id"]
    : [];
  const paymentAccount = (value: unknown) =>
    input.catalogos.cuentas.some((row) =>
      row.id === value && row.tipo !== "tarjeta_credito"
    ) ||
    hasResultId(results, "saldos", "cuentas", value);
  const valid = {
    movimiento_id: (value: unknown) =>
      hasResultId(results, "buscar_movimientos", "movimientos", value),
    meta_id: (value: unknown) =>
      hasResultId(
        results,
        "metas",
        "metas",
        value,
        (row) => accion !== "eliminar_meta_vacia" || row.ahorrado === 0,
      ),
    presupuesto_id: (value: unknown) =>
      hasResultId(results, "presupuestos", "presupuestos", value),
    pago_id: (value: unknown) =>
      hasResultId(
        results,
        "proximos_pagos",
        "pagos",
        value,
        (row) => row.tipo === "pago_esperado",
      ),
    tarjeta_id: (value: unknown) =>
      hasResultId(results, "saldos", "tarjetas", value) ||
      input.catalogos.cuentas.some((row) =>
        row.id === value && row.tipo === "tarjeta_credito"
      ),
    categoria_id: (value: unknown) =>
      input.catalogos.categorias.some((row) => row.id === value),
    cuenta_id: paymentAccount,
    cuenta_origen_id: paymentAccount,
    monto: positive,
  };
  const fields: Record<string, unknown> = {};
  for (const key of existingActions[accion]) {
    if (!valid[key](block[key])) return null;
    fields[key] = block[key];
  }
  for (const key of optionalFields as (keyof typeof valid)[]) {
    if (block[key] == null) continue;
    if (!valid[key](block[key])) return null;
    fields[key] = block[key];
  }
  return { accion, ...fields };
}

function actionProposal(block: Block, input: Input, results: ToolResult[]) {
  if (includes(kinds, block.accion)) {
    const accion = block.accion;
    const schema = actionSchema.properties[accion];
    const withNullableFields = (
      value: unknown,
      schema: object,
    ) => {
      if (!record(value) || !record(schema) || !record(schema.properties)) {
        return value;
      }
      const defaults = Object.fromEntries(
        Object.entries(schema.properties)
          .filter(([, property]) =>
            record(property) && property.nullable === true
          )
          .map(([key]) => [key, null]),
      );
      return { ...defaults, ...value };
    };
    const draft = accion === "presupuesto" && record(block[accion])
      ? { ...block[accion], periodo: block[accion].periodo ?? "mensual" }
      : block[accion];
    const projected = accion === "movimientos"
      ? Array.isArray(draft)
        ? draft.map((row) =>
          withNullableFields(row, movementSchema.properties.movimientos.items)
        )
        : draft
      : withNullableFields(draft, schema);
    const fields = Object.fromEntries(
      kinds.map((key) => [key, key === accion ? projected : null]),
    );
    try {
      const output = validateAction(
        { accion, motivo: null, ...fields },
        actionInput(input),
      );
      return output.accion === "ninguna"
        ? null
        : { ...output, accion: output.accion };
    } catch (failure) {
      if (!(failure instanceof InvalidModelOutput)) throw failure;
      return null;
    }
  }
  return typeof block.accion === "string" &&
      Object.hasOwn(existingActions, block.accion)
    ? existingProposal(block, input, results)
    : null;
}

function helpBlock(item: Article): Block {
  return {
    tipo: "pasos_ayuda",
    articulo_id: item.id,
    pasos: item.pasos,
    ruta_destino: item.ruta_destino,
  };
}

const numericTokens =
  /[+\-−]?\p{Nd}+(?:(?:[.,]\p{Nd}+)|(?:[ \u00a0\u202f]\p{Nd}{3}(?!\p{Nd})))*(?:\s?[%‰]|\s?(?:k|mm?|mn)(?!\p{L})|e[+-]?\p{Nd}+)?/giu;
const scaleWords =
  /\b(?:mil|millon(?:es)?|billon(?:es)?|trillon(?:es)?|centenas?|docenas?|decenas?|por ciento|por mil)\b/;
const numberWords =
  /\b(?:cero|uno|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez|once|doce|trece|catorce|quince|dieci\w+|veinti?\w*|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|cien(?:to(?:s)?)?|[a-z]+cient[oa]s|medio|media|mitad|doble|triple|cuadruple)\b/;
// The server never changes financial records. Only the phone can confirm a proposal.
const claimsWrite =
  /(?:^|\s)(?:registré|guardé|creé|anoté|agregué|añadí|actualicé|modifiqué|cambié|recategoricé|anulé|eliminé|archivé|cerré|pagué|aporté|resolví)(?=\s|[.,!?:;]|$)|\b(?:he|hemos) (?:registrado|guardado|creado|anotado|agregado|añadido|actualizado|modificado|cambiado|recategorizado|anulado|eliminado|archivado|cerrado|pagado|aportado|resuelto)\b/iu;

function normalizeNumber(token: string) {
  const normalized = token.replace(/[ \u00a0\u202f+]/g, "").replace("−", "-");
  const canonical = normalized.replace(/[.,](?=\d{3}(?:[.,]|$))/g, "")
    .replaceAll(",", ".");
  return /^-?\d+(?:\.\d+)?$/.test(canonical)
    ? String(Number(canonical))
    : normalized.toLowerCase();
}

function mentionedAmounts(value: string) {
  return [...value.matchAll(numericTokens)].map((match) => {
    const [raw] = match;
    const before = value.slice(0, match.index);
    const after = value.slice(match.index + raw.length);
    const pen = /(?:\bPEN|S\/\.?)\s*$/i.test(before) ||
      /^\s*(?:PEN|sol(?:es)?)\b/i.test(after);
    const usd = /(?:\bUSD|\$)\s*$/i.test(before) ||
      /^\s*(?:USD|d[oó]lar(?:es)?)\b/i.test(after);
    return {
      amount: normalizeNumber(raw),
      currency: pen && usd ? "?" : pen ? "PEN" : usd ? "USD" : null,
    };
  });
}

function grounding(
  input: Input,
  results: ToolResult[],
  insight = false,
) {
  const latest = input.conversacion.at(-1)!.texto;
  const numeric = new Set<string>();
  const add = (amount: string, currency?: string) => {
    numeric.add(amount);
    if (currency) numeric.add(currency + " " + amount);
  };
  for (const { amount, currency } of mentionedAmounts(latest)) {
    if (!insight && currency !== "?") {
      add(amount, currency ?? input.catalogos.moneda);
    }
  }
  for (const result of results) {
    if (result.herramienta === "ayuda_app") continue;
    for (const key of Object.keys(result.datos)) {
      if (key === "error") continue;
      for (const row of withRows(result, key)) {
        for (const [field, value] of Object.entries(row)) {
          if (typeof value === "number") {
            const unitless = insight &&
              ["meses", "cantidad", "participacion_pct"].includes(field);
            if (insight && !unitless) {
              numeric.add(String(row.moneda) + " " + String(value));
            } else {add(
                String(value),
                unitless ? undefined : String(row.moneda),
              );}
          }
        }
      }
    }
  }

  return (value: unknown, maxLength: number): value is string => {
    if (!text(value, maxLength)) return false;
    const words = labelWords(value);
    // Spelling or multiplying a grounded digit must not introduce a different quantity.
    if (
      scaleWords.test(words) || numberWords.test(words) ||
      /\b(?:un|una)\s+(?:sol(?:es)?|dolar(?:es)?|centimo(?:s)?)\b/.test(words)
    ) return false;
    return mentionedAmounts(value).every(({ amount, currency }) =>
      numeric.has(currency ? currency + " " + amount : amount)
    );
  };
}

const dataSummaries = {
  resumen_gastos: ["totales", "total", "El gasto total fue de"],
  saldos: ["patrimonio", "monto", "Tu patrimonio neto es de"],
  buscar_movimientos: ["movimientos", "monto", "El primer movimiento es de"],
  proximos_pagos: [
    "pagos",
    "monto",
    "El próximo pago con monto informado es de",
  ],
  metas: ["metas", "ahorrado", "El ahorro de la primera meta es de"],
  presupuestos: [
    "presupuestos",
    "consumido",
    "El consumo del primer presupuesto es de",
  ],
  deudas: ["deudas", "saldo_pendiente", "El saldo de la primera deuda es de"],
  flujo: ["totales", "ahorro_neto", "El ahorro neto fue de"],
} satisfies Partial<Record<PhoneTool, [string, string, string]>>;
const dataSuggestions = {
  productos: [
    "¿Dónde compro más barato la leche?",
    "¿Qué compro más en Tambo?",
  ],
  resumen_gastos: ["¿Y el mes pasado?", "¿Y por categoría?"],
  saldos: ["¿Cuánto debo en mis tarjetas?", "Ver mis próximos pagos"],
  buscar_movimientos: ["¿Y el mes pasado?", "Ver el resumen de mis gastos"],
  proximos_pagos: ["Ver mis deudas pendientes", "¿Cuánto tengo disponible?"],
  metas: ["Ver mis metas activas", "Crear una meta de ahorro"],
  presupuestos: ["¿Y el mes pasado?", "Crear un presupuesto"],
  deudas: ["¿Qué me deben?", "Ver mis próximos pagos"],
  flujo: ["¿Y el mes pasado?", "Ver mis gastos por categoría"],
} satisfies Partial<Record<PhoneTool, string[]>>;
const moneyFormat = new Intl.NumberFormat("en-US", {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const currencyList = new Intl.ListFormat("es-PE");

function amounts(rows: Record<string, unknown>[], field: string) {
  return rows.flatMap((row) => {
    const amount = row[field];
    if (typeof amount !== "number") return [];
    const symbol = row.moneda === "PEN" ? "S/" : "$";
    return [
      `${amount < 0 ? "-" : ""}${symbol} ${
        moneyFormat.format(Math.abs(amount))
      }`,
    ];
  });
}

function proposalText(proposal: Block, input: Input) {
  const question = input.conversacion.at(-1)!.texto;
  switch (proposal.accion) {
    case "presupuesto": {
      if (!record(proposal.presupuesto)) break;
      const budget = proposal.presupuesto;
      const category = Array.isArray(budget.categorias)
        ? currencyList.format(budget.categorias)
        : "";
      const request = budgetRequest(input);
      const merchant = request ? (request.category === category ? request.merchant : undefined)
        : budgetMerchantScope(input, category);
      const scope = merchant
        ? `${merchant} está en ${category}, así que el límite será para toda esa categoría. `
        : budgetChipCategory(input)
        ? "El límite cubre toda la categoría, en cualquier comercio. "
        : "";
      const amount = amounts([{ ...budget, moneda: request?.currency ?? input.catalogos.moneda }], "limite")[0];
      const cadence: Record<string, string> = {
        diario: "al día", semanal: "a la semana", quincenal: "cada quincena", mensual: "al mes",
      };
      const period = cadence[String(budget.periodo)] ?? "";
      return amount
        ? `${scope}Listo, te armé un límite de ${amount}${period ? " " + period : ""}${category ? " para " + category : ""}. Revísalo y confirma 👇`
        : `${scope}Te dejé el presupuesto listo para que le pongas un monto.`;
    }
    case "meta": {
      if (!record(proposal.meta)) break;
      const goal = proposal.meta;
      const amount = amounts([{ ...goal, moneda: input.catalogos.moneda }], "monto_objetivo")[0];
      const deadline = typeof goal.fecha_limite === "string"
        ? ` para el ${new Intl.DateTimeFormat("es-PE", { day: "numeric", month: "long", timeZone: "UTC" }).format(new Date(goal.fecha_limite))}`
        : "";
      return amount
        ? `¡Buen plan! Te dejé lista tu meta de ${amount}${deadline}. Dale una mirada y confirma 👇`
        : "¡Buen plan! Completa lo que falta en tu meta y revísala antes de confirmar.";
    }
    case "movimientos": {
      if (!Array.isArray(proposal.movimientos)) break;
      if (proposal.movimientos.length > 1) {
        return "Te dejé tus movimientos listos. Revísalos y confirma si todo cuadra 👇";
      }
      const [movement] = proposal.movimientos;
      if (!record(movement)) break;
      const amount = amounts([{ ...movement, moneda: movement.moneda ?? input.catalogos.moneda }], "monto")[0];
      const merchant = movement.comercio_dicho ?? movement.comercio;
      const kind = movement.tipo === "ingreso" ? "ingreso" : "gasto";
      if (amount) return `Te dejé listo tu ${kind} de ${amount}${merchant ? " en " + merchant : ""}. Dale una mirada antes de confirmar 👇`;
      break;
    }
    case "suscripcion":
      return "Te dejé listo el borrador de tu suscripción. Dale una mirada y confirma si todo cuadra.";
    case "transferencia":
      return "Te dejé lista la transferencia para que revises las cuentas y el monto antes de confirmar.";
    case "deuda":
      return "Te dejé lista la propuesta de deuda. Dale una mirada y confirma si todo cuadra.";
    case "compra_en_cuotas":
      return "Te dejé lista la compra en cuotas. Revisa los datos y confirma si todo cuadra.";
  }
  return proposalReviewText;
}

function summary(result: ToolResult, availableMoney: boolean, input: Input) {
  if (result.herramienta === "productos" && !result.datos.error) {
    return withRows(result, "productos").length
      ? "Estos son los productos y precios que encontré en tus boletas."
      : "Aún no encuentro esos productos en tus boletas. Adjunta una foto del comprobante para empezar.";
  }
  if (availableMoney) {
    const totals = amounts(withRows(result, "disponible"), "monto");
    return totals.length
      ? `Tu dinero disponible es de ${currencyList.format(totals)}.`
      : "No pude obtener el total de dinero disponible.";
  }
  const ranking = compoundExpenseQuestion(input)?.ranking ?? expenseRanking(input);
  if (
    result.herramienta === "resumen_gastos" &&
    typeof result.datos.limite === "number"
  ) {
    const group = result.datos.agrupacion;
    const labels = group === "categoria"
      ? ["categoría", "categorías"]
      : group === "cuenta"
      ? ["cuenta", "cuentas"]
      : ["comercio", "comercios"];
    const rows = withRows(result, "filas").filter((row) =>
      Number(row.monto) > 0 &&
      (group !== "comercio" || row.id !== "sin_asignar")
    );
    if (!rows.length) {
      return `No encontré gastos por ${labels[0]} en el periodo consultado.`;
    }
    const totals = new Map<
      string,
      { moneda: string; total: number; count: number }
    >();
    for (const row of rows.slice(0, result.datos.limite)) {
      const moneda = String(row.moneda);
      const total = totals.get(moneda) ?? { moneda, total: 0, count: 0 };
      total.total += Math.round(Number(row.monto) * 100);
      total.count++;
      totals.set(moneda, total);
    }
    return [...totals.values()].map(({ moneda, total, count }) => {
      const [figure] = amounts([{ moneda, total: total / 100 }], "total");
      if (count === 1) return `Tu ${labels[0]} con más gasto suma ${figure}.`;
      return `Tus ${count} ${labels[1]} con más gasto suman ${figure}.`;
    }).join(" ");
  }
  if (
    result.herramienta === "resumen_gastos" &&
    ranking?.name === "resumen_gastos" &&
    !/^\b(?:(?:dame|muestrame) el )?top\b/.test(
      labelWords(input.conversacion.at(-1)!.texto),
    )
  ) {
    const merchant = ranking.args.agrupar_por === "comercio";
    const [first] = withRows(result, "filas")
      .filter((row) =>
        !merchant || (row.id !== "sin_asignar" && row.nombre !== "Sin asignar")
      )
      .sort((a, b) => Number(b.monto) - Number(a.monto));
    if (!first) {
      return merchant
        ? "No encontré gastos con nombre de comercio en el periodo consultado."
        : "No encontré gastos por categoría en el periodo consultado.";
    }
    const period = ({
      este_mes: "este mes",
      mes_pasado: "el mes pasado",
      esta_semana: "esta semana",
      este_anio: "este año",
      ultimos_30_dias: "en los últimos 30 días",
      hoy: "hoy",
    })[ranking.args.periodo];
    const amount = amounts([first], "monto")[0];
    return merchant
      ? `Donde más gastas ${period} es ${first.nombre}: ${amount}.`
      : `La categoría en la que más gastas ${period} es ${first.nombre}: ${amount}.`;
  }
  if (
    result.herramienta === "buscar_movimientos" &&
    result.datos.orden === "monto_desc"
  ) {
    const [first] = withRows(result, "movimientos");
    return first
      ? `Tu gasto más grande fue ${first.nombre}: ${
        amounts([first], "monto")[0]
      }.`
      : "No encontré gastos en el periodo consultado.";
  }
  if (result.herramienta === "buscar_movimientos") {
    const route = movementQuestion(input);
    const movement = route?.name === "buscar_movimientos" ? route : null;
    const count = result.datos.total_movimientos;
    const scope = result.datos.instrumento_nombre ?? movement?.scope;
    const withInstrument = scope ? ` con ${scope}` : "";
    const when = movement?.when ? ` ${movement.when}` : "";
    if (typeof count !== "number" && movement) {
      return "Actualiza Kipu para consultar el conteo completo de tus movimientos.";
    }
    if (count === 0) return `No encontré movimientos${withInstrument}${when}.`;
    if (typeof count === "number") {
      const totals = withRows(result, "totales_por_tipo");
      const purchases = movement?.args.instrumento === "tarjeta_credito" &&
        totals.every(({ tipo }) => tipo === "gasto");
      const labels = purchases ? ["compra", "compras"] : ["movimiento", "movimientos"];
      const breakdown = ["ingreso", "gasto", "transferencia"].flatMap((type) => {
        const rows = totals.filter(({ tipo }) => tipo === type);
        if (!rows.length) return [];
        const quantity = rows.reduce((sum, row) => sum + Number(row.cantidad), 0);
        const names = type === "ingreso" ? ["ingreso", "ingresos"] :
          type === "transferencia" ? ["transferencia", "transferencias"] :
          movement?.args.canal_pago ? ["pago", "pagos"] : ["gasto", "gastos"];
        const total = currencyList.format(amounts(rows, "total"));
        return [purchases ? `por ${total}` : `${quantity} ${names[quantity === 1 ? 0 : 1]} por ${total}`];
      });
      const extra = count - withRows(result, "movimientos").length;
      return `Hiciste ${count} ${labels[count === 1 ? 0 : 1]}${withInstrument}${when}${purchases ? " " : ": "}${currencyList.format(breakdown)}.` +
        (extra > 0 ? ` Mostré ${count - extra} en la lista, y ${extra} más figuran en el conteo.` : "");
    }
  }
  if (result.herramienta === "saldos") {
    const inventory = balanceInventory(input.conversacion.at(-1)!.texto);
    if (inventory) {
      const count = result.datos[`total_${inventory}`] ??
        withRows(result, inventory).length;
      const singular = inventory === "cuentas"
        ? "cuenta"
        : "tarjeta de crédito";
      const plural = inventory === "cuentas"
        ? "cuentas"
        : "tarjetas de crédito";
      const label = count === 1 ? singular : plural;
      const totals = inventory === "cuentas"
        ? amounts(withRows(result, "disponible"), "monto")
        : [];
      return `Tienes ${count} ${label}.${
        totals.length
          ? ` Tu dinero disponible es de ${currencyList.format(totals)}.`
          : ""
      }`;
    }
    const filter = namedBalanceQuestion(input);
    if (filter?.cuenta_id) {
      const card = withRows(result, "tarjetas").find((row) =>
        row.id === filter.cuenta_id
      );
      if (card) {
        return `La deuda actual de ${card.nombre} es de ${
          amounts([card], "deuda")[0]
        }.`;
      }
      const account = withRows(result, "cuentas").find((row) =>
        row.id === filter.cuenta_id
      );
      if (account) {
        return `Tienes ${amounts([account], "saldo")[0]} en ${account.nombre}.`;
      }
      const requested = input.catalogos.cuentas.find(({ id }) => id === filter.cuenta_id);
      const channel = requested?.alias_canal ?? requested?.nombre;
      if (requested?.tipo === "billetera" && channel) {
        const parents = withRows(result, "cuentas").filter((row) =>
          Array.isArray(row.afiliadas) && row.afiliadas.some((name) =>
            typeof name === "string" && labelWords(name) === labelWords(channel)
          )
        );
        if (parents.length === 1) {
          const [parent] = parents;
          const emoji = labelWords(channel) === "yape" ? " 💜" : ".";
          return `Tu ${channel} está afiliado a ${parent.nombre}, que tiene ${amounts([parent], "saldo")[0]}${emoji}`;
        }
      }
      return "No encontré el saldo de esa cuenta o tarjeta. ¿Puedes confirmar el nombre?";
    }
    if (filter?.solo_tarjetas) {
      const cards = withRows(result, "tarjetas");
      return cards.length
        ? `Deuda actual por tarjeta: ${
          currencyList.format(cards.map((card) =>
            `${card.nombre}, ${amounts([card], "deuda")[0]}`
          ))
        }.`
        : "No encontré tarjetas activas.";
    }
    const totals = amounts(withRows(result, "disponible"), "monto");
    if (totals.length) return `Tienes ${currencyList.format(totals)} disponibles. Aquí van tus saldos 👇`;
  }
  if (result.herramienta === "presupuestos") {
    const name = namedBudgetQuestion(input.conversacion.at(-1)!.texto);
    const rows = withRows(result, "presupuestos");
    const matching = name
      ? rows.filter((row) => labelWords(String(row.nombre)) === name)
      : rows;
    if (name && !matching.length) {
      return "No encontré un presupuesto con ese nombre en el periodo consultado.";
    }
    if (matching.length === 1) {
      const [row] = matching;
      const remaining = Math.round(Number(row.limite) * 100) -
        Math.round(Number(row.consumido) * 100);
      const [figure] = amounts([{
        ...row,
        restante: Math.abs(remaining) / 100,
      }], "restante");
      const consumed = amounts([row], "consumido")[0];
      return `En ${row.nombre}, ${
        /\b(?:consumo|consumi|consumido|use|usado)\b/.test(
            labelWords(input.conversacion.at(-1)!.texto),
          )
          ? `has consumido ${consumed} y `
          : ""
      }${
        remaining >= 0
          ? `te quedan ${figure}`
          : `superaste el límite por ${figure}`
      }.`;
    }
    if (name) {
      return `Encontré ${matching.length} periodos o coincidencias en presupuestos para ese nombre.`;
    }
  }
  if (
    result.herramienta === "proximos_pagos" && result.datos.solo_cuotas === true
  ) {
    const [amount] = amounts(withRows(result, "pagos"), "monto");
    return amount
      ? `La próxima cuota pendiente es de ${amount}.`
      : "No encontré cuotas pendientes en el periodo consultado.";
  }
  const [key, field, prefix] =
    dataSummaries[result.herramienta as keyof typeof dataSummaries];
  const values = amounts(withRows(result, key), field);
  if (values.length) {
    const figure = key === "totales" || key === "patrimonio"
      ? currencyList.format(values)
      : values[0];
    return `${prefix} ${figure}.`;
  }
  return "Por ahora no tengo montos para mostrarte.";
}

export function responseBlocks(
  value: Record<string, unknown>,
  input: Input,
  results: ToolResult[],
  articles: Article[],
  allowProposals: boolean,
): Block[] {
  const subscriptions = results.find(({ herramienta }) =>
    herramienta === "suscripciones"
  );
  if (subscriptions) {
    if (subscriptions.datos.error) {
      return [{
        tipo: "texto",
        texto: "No pude consultar tus pagos recurrentes. Inténtalo de nuevo en un momento.",
      }];
    }
    const count = subscriptions.datos.total_recurrencias;
    if (count === 0) {
      return [
        { tipo: "texto", texto: "Todavía no tienes suscripciones registradas. ¿Quieres que te ayude a registrar una?" },
        { tipo: "sugerencias", opciones: ["Quiero registrar una suscripción"] },
      ];
    }
    const totals = amounts(withRows(subscriptions, "totales"), "monto");
    const label = count === 1 ? "pago recurrente activo" : "pagos recurrentes activos";
    const monthly = totals.length ? `, por unos ${currencyList.format(totals)} al mes` : "";
    return [
      { tipo: "texto", texto: `Tienes ${count} ${label}${monthly}. Esta es tu lista 👇` },
      { tipo: "suscripciones", id_llamada: subscriptions.id_llamada, enlace: "recurrences" },
    ];
  }
  if (value.fuera_de_alcance === true) {
    return [
      {
        tipo: "texto",
        texto:
          "Puedo ayudarte con tus finanzas personales y con el uso de Kipu.",
      },
      {
        tipo: "sugerencias",
        opciones: [
          "Ver mis gastos",
          "Consultar mis saldos",
          "Aprender a usar Kipu",
        ],
      },
    ];
  }
  const insights = results.filter(isInsightResult);
  const [primaryInsight, ...otherInsights] = insights;
  const question = input.conversacion.at(-1)!.texto;
  if (primaryInsight) {
    const grounded = grounding(input, insights, true);
    const advice = Array.isArray(value.bloques)
      ? value.bloques.slice(0, 12).flatMap((block) => {
        if (!record(block) || block.tipo !== "texto") return [];
        const normalized = plainText(block.texto);
        return typeof normalized === "string" &&
            [...normalized].length <= 500 && grounded(normalized, 500)
          ? [...segmenter.segment(normalized)].map(({ segment }) =>
            segment.trim()
          ).filter((sentence) =>
            !claimsWrite.test(sentence) && !unsafeInsightAdvice(sentence) &&
            !sentence.includes("?")
          )
          : [];
      }).slice(0, 3)
      : [];
    const blocks = insightResponseBlocks([primaryInsight, ...otherInsights], advice);
    const otherResults = results.filter((result) => !isInsightResult(result));
    const ranking = compoundExpenseQuestion(input)?.ranking;
    const ranked = ranking && otherResults.find(({ herramienta }) => herramienta === ranking.name);
    const cards = ranked && ranking
      ? [{ tipo: ranking.card, id_llamada: ranked.id_llamada, enlace: ranking.route }]
      : Array.isArray(value.bloques)
      ? value.bloques.filter((block) =>
        record(block) && typeof block.tipo === "string" &&
        Object.hasOwn(dataBlocks, block.tipo) && !Object.hasOwn(insightBlocks, block.tipo)
      )
      : [];
    const data = responseBlocks({ bloques: cards }, input, otherResults, [], false);
    if (ranked || data.some(({ tipo }) => Object.hasOwn(dataBlocks, tipo))) {
      return [
        ...data.filter(({ tipo }) => tipo !== "sugerencias"),
        ...blocks,
      ];
    }
    return blocks;
  }
  if (namedGoalRemaining(question)) {
    const result = results.find(({ herramienta }) => herramienta === "metas");
    if (!result || result.datos.error) {
      return [{ tipo: "texto", texto: "Me costó cargar tus metas. ¿Probamos de nuevo en un ratito?" }];
    }
    const rows = withRows(result, "metas");
    const [goal] = rows;
    if (rows.length === 1 && typeof goal.faltante === "number") {
      const [amount] = amounts([goal], "faltante");
      return [
        { tipo: "texto", texto: goal.faltante === 0
          ? `Ya alcanzaste el monto objetivo de «${goal.nombre}».`
          : `Te faltan ${amount} para «${goal.nombre}».` },
        { tipo: "metas", id_llamada: result.id_llamada },
      ];
    }
    return [
      { tipo: "texto", texto: rows.length > 1
        ? "Encontré varias metas con ese nombre. ¿Cuál es el nombre completo?"
        : rows.length === 1
        ? "Actualiza Kipu para consultar cuánto falta para esa meta."
        : "No encontré una meta con ese nombre. ¿Quieres ver tu lista de metas?" },
      { tipo: "sugerencias", opciones: ["Ver mis metas"] },
    ];
  }
  const payment = allowProposals ? expectedPaymentQuestion(question) : null;
  if (payment && /^marca/.test(labelWords(question))) {
    const result = results.find(({ herramienta }) =>
      herramienta === "proximos_pagos"
    );
    const eligible = result
      ? withRows(result, "pagos").filter((row) =>
        row.tipo === "pago_esperado" &&
        (!payment.esteMes ||
          String(row.fecha).slice(0, 7) === input.fecha_local.slice(0, 7))
      )
      : [];
    const exact = eligible.filter((row) =>
      labelWords(String(row.nombre)) === payment.texto
    );
    const matches = exact.length
      ? exact
      : eligible.filter((row) =>
        ` ${labelWords(String(row.nombre))} `.includes(` ${payment.texto} `)
      );
    if (matches.length === 1) {
      return [
        { tipo: "texto", texto: proposalReviewText },
        {
          tipo: "propuesta_accion",
          accion: "resolver_pago_esperado",
          pago_id: matches[0].id,
          resumen: proposalLabels.resolver_pago_esperado,
        },
      ];
    }
    return [{
      tipo: "texto",
      texto: matches.length > 1
        ? "Encontré varios pagos con ese nombre. ¿Me dices el nombre completo o cuándo vence?"
        : "No encontré ese pago pendiente en esas fechas. ¿Con qué nombre lo registraste?",
    }];
  }
  const grounded = grounding(input, results);
  const candidates: Block[] = [];
  if (Array.isArray(value.bloques)) {
    for (const block of value.bloques.slice(0, 12)) {
      if (!record(block) || typeof block.tipo !== "string") continue;
      if (!allowProposals && block.tipo === "propuesta_accion") continue;
      candidates.push({ ...block, tipo: block.tipo });
    }
  }

  const cardResults = new Map<Block, ToolResult>();
  for (const block of candidates) {
    if (!Object.hasOwn(dataBlocks, block.tipo)) continue;
    const tool = dataBlocks[block.tipo as keyof typeof dataBlocks];
    const result = results.find((result) =>
      result.herramienta === tool &&
      result.id_llamada === block.id_llamada && !result.datos.error
    );
    if (result) cardResults.set(block, result);
  }
  const groundedLabel = (value: unknown, maxLength: number): value is string =>
    grounded(value, maxLength) &&
    (cardResults.size === 0 || mentionedAmounts(value).length === 0);

  const output: Block[] = [];
  let remaining = 3;
  let hasProposal = false;
  for (const block of candidates) {
    const { tipo } = block;
    if (tipo === "texto") {
      const normalized = plainText(block.texto);
      if (remaining === 0 || !grounded(normalized, 500)) continue;
      const sentences = [...segmenter.segment(normalized)]
        .filter(({ segment }) => !claimsWrite.test(segment))
        .slice(0, remaining);
      if (sentences.length === 0) continue;
      remaining -= sentences.length;
      output.push({
        tipo,
        texto: sentences.map(({ segment }) => segment).join("").trim(),
      });
    } else if (cardResults.has(block)) {
      output.push({
        tipo,
        id_llamada: block.id_llamada,
        ...(groundedLabel(block.titulo, 80) && { titulo: block.titulo }),
        ...(allowedRoute(block.enlace) && { enlace: block.enlace }),
      });
    } else if (tipo === "propuesta_accion" && !hasProposal) {
      const proposal = actionProposal(block, input, results);
      if (proposal) {
        hasProposal = true;
        output.push({
          tipo,
          ...proposal,
          resumen: proposalLabels[proposal.accion],
        });
      }
    } else if (tipo === "pasos_ayuda") {
      const item = articles.find(({ id }) => id === block.articulo_id);
      if (item) output.push(helpBlock(item));
    } else if (tipo === "sugerencias" && Array.isArray(block.opciones)) {
      const opciones = [
        ...new Set(
          block.opciones.filter((option) => groundedLabel(option, 70)),
        ),
      ].slice(0, 4);
      if (opciones.length > 0) output.push({ tipo, opciones });
    } else if (
      tipo === "enlace" && allowedRoute(block.ruta) &&
      groundedLabel(block.etiqueta, 80)
    ) {
      output.push({ tipo, ruta: block.ruta, etiqueta: block.etiqueta });
    }
  }

  const hasProposalCandidate = candidates.some(({ tipo }) =>
    tipo === "propuesta_accion"
  );
  if (
    !hasProposalCandidate && articles.length === 1 &&
    !output.some(({ tipo }) => tipo === "pasos_ayuda")
  ) {
    output.push(helpBlock(articles[0]));
  }
  const helpDestinations = new Set(
    output.filter(({ tipo }) => tipo === "pasos_ayuda").map((block) =>
      block.ruta_destino
    ),
  );
  if (helpDestinations.size) {
    const extra = output.find(({ tipo, ruta }) =>
      tipo === "enlace" && !helpDestinations.has(ruta)
    );
    const withoutLinks = output.filter(({ tipo }) => tipo !== "enlace");
    if (extra) {
      const lastArticle = withoutLinks.findLastIndex(({ tipo }) =>
        tipo === "pasos_ayuda"
      );
      withoutLinks.splice(lastArticle + 1, 0, extra);
    }
    output.splice(0, output.length, ...withoutLinks);
  }
  if (hasProposalCandidate) {
    const clarification = output.find(({ tipo, texto }) =>
      tipo === "texto" &&
      typeof texto === "string" &&
      /\b(?:monto|importe|cuenta|tarjeta|categor[ií]a|fecha|nombre|persona|comercio|cuotas|frecuencia|presupuesto|pago)\b/i
        .test(texto) &&
      texto.includes("?")
    )?.texto;
    const candidate = candidates.find(({ tipo }) =>
      tipo === "propuesta_accion"
    );
    const questions: Record<string, string> = {
      movimientos: "¿Cuánto fue y qué compraste o recibiste?",
      transferencia: "¿Cuánto quieres registrar y entre qué cuentas?",
      meta: "¿Para qué quieres ahorrar y cuánto te gustaría juntar?",
      deuda: "¿Quién le debe a quién y cuánto es?",
      presupuesto: budgetRequest(input)
        ? "¿En qué categoría quieres que ponga ese límite?"
        : "¿Cuánto quieres gastar como máximo y en qué categoría?",
      suscripcion: "¿Qué servicio pagas, cuánto cuesta y cada cuánto te cobran?",
      compra_en_cuotas: "¿Cuánto costó la compra, con qué tarjeta y en cuántas cuotas?",
    };
    const prepared = output.find(({ tipo }) => tipo === "propuesta_accion");
    return [
      {
        tipo: "texto",
        texto: prepared ? proposalText(prepared, input) : clarification ??
          questions[String(candidate?.accion)] ?? "¿Qué quieres registrar? Cuéntame un poquito más.",
      },
      ...output.filter(({ tipo }) => tipo !== "texto"),
    ];
  }

  const cashResult = availableMoneyQuestion(input.conversacion.at(-1)!.texto)
    ? results.find(({ herramienta }) => herramienta === "saldos")
    : undefined;
  const primary = cashResult ?? cardResults.values().next().value;
  if (primary) {
    const merchantCategories = Array.isArray(primary.datos.categorias_comercio)
      ? primary.datos.categorias_comercio
      : [];
    const merchantSummary = primary.herramienta === "resumen_gastos" &&
      (primary.datos.agrupacion === "comercio" || merchantCategories.length > 0);
    const [topRow] = withRows(primary, "filas");
    const categoryId = merchantSummary ? merchantCategories[0] : topRow?.id;
    const budgetCategory = primary.herramienta === "resumen_gastos" &&
      input.catalogos.categorias.find(({ id }) => id === categoryId);
    const budget = budgetCategory &&
      input.catalogos.categorias.filter(({ nombre }) =>
        labelWords(nombre) === labelWords(budgetCategory.nombre)
      ).length === 1
      ? `Crear presupuesto para ${budgetCategory.nombre}`
      : null;
    const texto = summary(primary, Boolean(cashResult), input) +
      (merchantCategories.length > 1 && budgetCategory
        ? ` El comercio tiene gastos en varias categorías. En la moneda consultada, la de mayor gasto es «${budgetCategory.nombre}».`
        : "");
    const blocks = output.filter((block) => {
      if (block.tipo === "texto") return false;
      if (block.tipo === "lista_movimientos") {
        const result = results.find(({ id_llamada }) => id_llamada === block.id_llamada);
        return result?.datos.total_movimientos !== 0 &&
          !(movementQuestion(input)?.name === "buscar_movimientos" &&
            result?.datos.total_movimientos === undefined);
      }
      if (block.tipo !== "resumen_gastos") return true;
      const result = results.find(({ id_llamada }) =>
        id_llamada === block.id_llamada
      );
      return !result || !Array.isArray(result.datos.total_periodo) ||
        withRows(result, "filas").length > 0;
    });
    if (!cardResults.size) return [{ tipo: "texto", texto }, ...blocks];

    const options = blocks.flatMap(({ tipo, opciones }) =>
      tipo === "sugerencias" ? opciones as string[] : []
    ).filter((option) =>
      !merchantSummary || !/\bpresupuestos?\b/.test(labelWords(option))
    );
    const defaults =
      dataSuggestions[primary.herramienta as keyof typeof dataSuggestions];
    const opciones = [
      ...new Set([
        ...(merchantSummary && grounded(budget, 70) ? [budget] : []),
        ...options,
        defaults[0],
        ...(grounded(budget, 70) ? [budget] : []),
        ...defaults.slice(1),
      ]),
    ].slice(0, options.length > 2 ? 3 : 2);
    return [
      { tipo: "texto", texto },
      ...blocks.filter(({ tipo }) => tipo !== "sugerencias"),
      { tipo: "sugerencias", opciones },
    ];
  }
  if (!output.some(({ tipo }) => tipo === "texto")) {
    output.unshift({
      tipo: "texto",
      texto: output.length
        ? "Aquí tienes el detalle 👇"
        : budgetIntent(labelWords(input.conversacion.at(-1)!.texto))
        ? "¿Cuánto quieres gastar como máximo y en qué categoría?"
        : "¿Me cuentas un poquito más para poder ayudarte?",
    });
  }
  return output;
}
