import { kinds, validateAction } from "../_shared/action-ai.ts";
import {
  InvalidModelOutput,
  labelWords,
  record,
} from "../_shared/movement-ai.ts";
import {
  actionInput,
  id,
  includes,
  type Input,
  type PhoneTool,
  positive,
  text,
  type ToolResult,
} from "./contract.ts";
import { type Article } from "./help.ts";
import { allowedRoute } from "./routes.ts";

export const dataBlocks = {
  resumen_gastos: "resumen_gastos",
  saldos: "saldos",
  lista_movimientos: "buscar_movimientos",
  proximos_pagos: "proximos_pagos",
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

function withRows(result: ToolResult, key: string): Record<string, unknown>[] {
  // Phone rows have already been projected by the corresponding result schema.
  return (result.datos[key] as Record<string, unknown>[]) ?? [];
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
    const fields = Object.fromEntries(
      kinds.map((key) => [key, key === accion ? block[key] : null]),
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

function grounding(input: Input, results: ToolResult[]) {
  const latest = input.conversacion.at(-1)!.texto;
  const numeric = new Set<string>();
  const add = (amount: string, currency: string) => {
    numeric.add(amount);
    numeric.add(currency + " " + amount);
  };
  for (const { amount, currency } of mentionedAmounts(latest)) {
    if (currency !== "?") add(amount, currency ?? input.catalogos.moneda);
  }
  for (const result of results) {
    if (result.herramienta === "ayuda_app") continue;
    for (const key of Object.keys(result.datos)) {
      if (key === "error") continue;
      for (const row of withRows(result, key)) {
        for (const value of Object.values(row)) {
          if (typeof value === "number") add(String(value), String(row.moneda));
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

export function responseBlocks(
  value: Record<string, unknown>,
  input: Input,
  results: ToolResult[],
  articles: Article[],
) {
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
  const grounded = grounding(input, results);
  const candidates: Block[] = [];
  if (Array.isArray(value.bloques)) {
    for (const block of value.bloques.slice(0, 12)) {
      if (!record(block) || typeof block.tipo !== "string") continue;
      candidates.push({ ...block, tipo: block.tipo });
    }
  }

  const output: Block[] = [];
  let remaining = 3;
  let hasProposal = false;
  for (const block of candidates) {
    const { tipo } = block;
    if (tipo === "texto" && grounded(block.texto, 500) && remaining > 0) {
      const sentences = [...segmenter.segment(block.texto)]
        .filter(({ segment }) => !claimsWrite.test(segment))
        .slice(0, remaining);
      if (sentences.length === 0) continue;
      remaining -= sentences.length;
      output.push({
        tipo,
        texto: sentences.map(({ segment }) => segment).join("").trim(),
      });
    } else if (Object.hasOwn(dataBlocks, tipo)) {
      const tool = dataBlocks[tipo as keyof typeof dataBlocks];
      if (
        results.some((result) =>
          result.herramienta === tool &&
          result.id_llamada === block.id_llamada && !result.datos.error
        )
      ) {
        output.push({
          tipo,
          id_llamada: block.id_llamada,
          ...(grounded(block.titulo, 80) && { titulo: block.titulo }),
          ...(allowedRoute(block.enlace) && { enlace: block.enlace }),
        });
      }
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
        ...new Set(block.opciones.filter((option) => grounded(option, 70))),
      ].slice(0, 4);
      if (opciones.length > 0) output.push({ tipo, opciones });
    } else if (
      tipo === "enlace" && allowedRoute(block.ruta) &&
      grounded(block.etiqueta, 80)
    ) {
      output.push({ tipo, ruta: block.ruta, etiqueta: block.etiqueta });
    }
  }

  if (hasProposal) {
    return [
      {
        tipo: "texto",
        texto: "Revisa la propuesta en Kipu antes de continuar.",
      },
      ...output.filter(({ tipo }) => tipo !== "texto"),
    ];
  }
  if (candidates.some(({ tipo }) => tipo === "propuesta_accion")) {
    return [
      {
        tipo: "texto",
        texto: "No pude preparar la propuesta. ¿Puedes darme más detalles?",
      },
      ...output.filter(({ tipo }) => tipo !== "texto"),
    ];
  }
  if (
    articles.length === 1 && !output.some(({ tipo }) => tipo === "pasos_ayuda")
  ) {
    output.push(helpBlock(articles[0]));
  }
  if (!output.some(({ tipo }) => tipo === "texto")) {
    output.unshift({
      tipo: "texto",
      texto: output.length
        ? "Puedes revisar el detalle a continuación."
        : "No pude completar la consulta. ¿Puedes darme más detalles?",
    });
  }
  return output;
}
