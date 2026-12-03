import { accountTypes, type ActionInput } from "../_shared/action-ai.ts";
import { goalProjectionRoute, projectionTool } from "./goal_projection.ts";
export { goalProjectionRoute } from "./goal_projection.ts";
import {
  cleanLabel,
  date,
  editDistance,
  labelWords,
  money,
  record,
} from "../_shared/movement-ai.ts";
import {
  insightQuestion,
  type InsightTool,
  insightTools,
  isInsightTool,
  parseInsightResult,
  requestsExpenseTrend,
} from "./insights.ts";

const screens = [
  "dinero",
  "movimientos",
  "planificacion",
  "analisis",
  "otro",
] as const;
const currencies = ["PEN", "USD"] as const;
const goalStates = ["activa", "completada", "archivada", "bloqueada"] as const;
const debtDirections = ["debo", "me_deben"] as const;
const movementTypes = ["gasto", "ingreso", "transferencia"] as const;
const movementChannels = ["yape", "plin"] as const;
const movementInstruments = ["tarjeta_credito", "tarjeta_debito", "efectivo"] as const;
const months = [
  "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio",
  "agosto", "septiembre", "octubre", "noviembre", "diciembre",
];
const groups = ["categoria", "comercio", "cuenta"] as const;
const keywords = [
  "hoy",
  "este_mes",
  "mes_pasado",
  "esta_semana",
  "ultimos_30_dias",
  "este_anio",
] as const;

export const includes = <T extends string>(
  values: readonly T[],
  value: unknown,
): value is T =>
  typeof value === "string" && (values as readonly string[]).includes(value);
export const id = (value: unknown): value is string =>
  typeof value === "string" && /^[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,99}$/.test(value);
export const text = (value: unknown, length: number): value is string =>
  typeof value === "string" && [...value].length <= length &&
  value === cleanLabel(value, length);
export const integer = (
  value: unknown,
  min: number,
  max: number,
): value is number =>
  typeof value === "number" && Number.isInteger(value) && value >= min &&
  value <= max;
export const positive = (value: unknown): value is number =>
  money(value) && value !== null;
const signedMoney = (value: unknown): value is number =>
  typeof value === "number" && (value === 0 || positive(Math.abs(value)));
const nonnegative = (value: unknown): value is number =>
  value === 0 || positive(value);
const nullable = (check: Validator): Validator => (value) =>
  value === null || check(value);

type Currency = typeof currencies[number];
type AccountType = typeof accountTypes[number];
type Catalog = { id: string; nombre: string };
type Account = Catalog & { tipo: AccountType; alias_canal?: string };
type Merchant = Catalog & { categoria_id?: string };
type Catalogs = {
  cuentas: Account[];
  categorias: Catalog[];
  comercios: Merchant[];
  monedas: Currency[];
  moneda: Currency;
};
type Message = {
  rol: "usuario" | "asistente";
  texto: string;
  bloques_resumen?: string[];
};
export type Input = {
  conversacion: Message[];
  pantalla: typeof screens[number];
  fecha_local: string;
  zona_horaria: string;
  catalogos: Catalogs;
};
export type AgentRequest = {
  input: Input;
  ronda?: { turn_token: string; resultados: unknown[] };
  imagen?: ReceiptImage;
  adjuntos?: ReceiptImage[];
};

const receiptMimeTypes = ["image/jpeg", "image/png", "image/webp", "application/pdf"] as const;
export const maxReceiptAttachments = 5;
type SunatQr = {
  ruc: string;
  tipo: string;
  serie: string;
  numero: string;
  igv: string;
  total: string;
  fecha: string;
};

function validQr(qr: unknown, today: string): qr is SunatQr {
  if (
    !record(qr) ||
    !allowedKeys(qr, [
      "ruc",
      "tipo",
      "serie",
      "numero",
      "igv",
      "total",
      "fecha",
    ])
  ) return false;
  const { ruc, tipo, serie, numero, igv, total, fecha } = qr;
  if (
    typeof ruc !== "string" || !/^\d{11}$/.test(ruc) ||
    typeof serie !== "string" ||
    !(tipo === "03" && /^B[A-Z0-9]{3}$/.test(serie) ||
      tipo === "01" && /^F[A-Z0-9]{3}$/.test(serie)) ||
    typeof numero !== "string" || !/^[1-9]\d{0,7}$/.test(numero) ||
    !date(fecha) || fecha < "1900-01-01" || fecha > today
  ) return false;
  const sum = [5, 4, 3, 2, 7, 6, 5, 4, 3, 2].reduce(
    (sum, weight, i) => sum + Number(ruc[i]) * weight,
    0,
  );
  const amount = /^\d{1,9}(?:\.\d{1,2})?$/;
  return (11 - sum % 11) % 10 === Number(ruc[10]) &&
    typeof total === "string" && amount.test(total) &&
    positive(Number(total)) && typeof igv === "string" && amount.test(igv) &&
    Number(igv) <= Number(total);
}

type ReceiptImage = {
  mime: typeof receiptMimeTypes[number];
  base64: string;
  qr?: SunatQr;
};
export const maxReceiptBase64 = 4 * Math.ceil(2 * 1024 * 1024 / 3);

function receiptImage(value: unknown, today: string): ReceiptImage | null {
  if (
    !record(value) || !allowedKeys(value, ["mime", "base64", "qr"]) ||
    (value.qr !== undefined && !validQr(value.qr, today)) ||
    !includes(receiptMimeTypes, value.mime) ||
    typeof value.base64 !== "string" ||
    value.base64.length < 16 || value.base64.length > maxReceiptBase64 ||
    value.base64.length % 4 !== 0 ||
    !/^[A-Za-z0-9+/]+={0,2}$(?!\s)/.test(value.base64)
  ) return null;
  const padding = value.base64.endsWith("==")
    ? 2
    : value.base64.endsWith("=")
    ? 1
    : 0;
  if (value.base64.length / 4 * 3 - padding > 2 * 1024 * 1024) return null;
  const header = atob(value.base64.slice(0, 16));
  const matchesMime = value.mime === "image/jpeg"
    ? header.startsWith("\xff\xd8\xff")
    : value.mime === "image/png"
    ? header.startsWith("\x89PNG\r\n\x1a\n")
    : value.mime === "application/pdf"
    ? header.startsWith("%PDF-")
    : header.startsWith("RIFF") && header.slice(8) === "WEBP";
  return matchesMime
    ? {
      mime: value.mime,
      base64: value.base64,
      ...(value.qr && { qr: value.qr }),
    }
    : null;
}

export function availableMoneyQuestion(
  question: string,
): { moneda?: Currency } | null {
  const match =
    /^(?:cuanto (?:dinero )?(?:tengo disponible|me queda|puedo gastar)|cuanta plata (?:tengo disponible|me queda))(?: (?:hoy|ahora|en total|para gastar))?(?: en (soles|pen|dolares|usd))?$/
      .exec(labelWords(question));
  if (!match) return null;
  if (!match[1]) return {};
  return { moneda: /soles|pen/.test(match[1]) ? "PEN" : "USD" };
}

export function productQuestion(input: Input) {
  const raw = labelWords(input.conversacion.at(-1)!.texto);
  const vocabulary = ["cuanto", "gasto", "donde", "compro", "barato"];
  const words = raw.split(" ");
  // Correct only the question prefix. Preserve the actual product or merchant name.
  const prefix = words.slice(0, 5).map((word) => {
    if (vocabulary.includes(word) || word === "barata" || word === "compre") {
      return word;
    }
    const transposed = vocabulary.find((candidate) => {
      if (word.length !== candidate.length) return false;
      const first = [...word].findIndex((letter, index) =>
        letter !== candidate[index]
      );
      return first >= 0 && first + 1 < word.length &&
        word.slice(0, first) + word[first + 1] + word[first] +
              word.slice(first + 2) === candidate;
    });
    return transposed ?? normalizeDictationWord(word, vocabulary);
  });
  const phrase = prefix.concat(words.slice(5)).join(" ");
  const patterns = [
    ["gasto", /^cuanto gasto en (.+)$/],
    ["precio", /^donde (?:compro|compre) mas barat[oa] (.+)$/],
    ["comercio", /^que compro mas en (.+)$/],
  ] as const;
  for (const [modo, pattern] of patterns) {
    const match = pattern.exec(phrase);
    if (!match) continue;
    const length = match[1].split(" ").length;
    const texto = words.slice(-length).join(" ").replace(
      /^(?:el|las?|los) /,
      "",
    );
    if (!text(texto, 100)) return null;
    if (
      modo === "gasto" &&
      (input.catalogos.categorias.concat(input.catalogos.comercios)
        .some((item) => labelWords(item.nombre) === texto) ||
        /\b(?:mes|semana|ano|hoy|ayer|categoria|cuenta)\b/.test(texto))
    ) return null;
    return { name: "productos" as const, args: { texto, modo } };
  }
  return null;
}

export function namedBalanceQuestion(input: Input) {
  const question = labelWords(input.conversacion.at(-1)!.texto);
  const debt = /^(?:cuanto debo|cuanta deuda tengo|cual es (?:la|mi) deuda)\b/;
  const balance = /^(?:cuanto (?:dinero )?tengo|cual es (?:(?:el|mi) )?saldo|que saldo tengo)\b/;
  const matches = input.catalogos.cuentas.flatMap(({ id, nombre, tipo, alias_canal }) => {
    if (debt.test(question) ? tipo !== "tarjeta_credito" : !balance.test(question)) return [];
    const names = [nombre, alias_canal].filter((name): name is string =>
      Boolean(name && ` ${question} `.includes(` ${labelWords(name)} `))
    );
    return names.length ? [{ id, length: Math.max(...names.map((name) => name.length)) }] : [];
  }).sort((a, b) => b.length - a.length);
  const [first, second] = matches;
  if (first && first.length !== second?.length) {
    return { cuenta_id: first.id };
  }
  if (
    /^(?:cuanto debo|cuanta deuda tengo) en mis tarjetas(?: de credito)?$/.test(
      question,
    )
  ) {
    return { solo_tarjetas: true };
  }
  return null;
}

export function balanceInventory(
  question: string,
): "cuentas" | "tarjetas" | null {
  const words = labelWords(question).replace(
    /^(que|quw) ([a-z]+) (tengo|tenfo)$/,
    (_, _start, kind) =>
      "que " + normalizeDictationWord(kind, ["cuentas", "tarjetas"]) + " tengo",
  );
  const match =
    /^(?:que |cuales son |cuantas |(?:muestrame|ver|lista) )(?:mis )?(cuentas|tarjetas)(?: (?:bancarias|de credito))?(?: tengo)?$/
      .exec(words);
  return match ? match[1] as "cuentas" | "tarjetas" : null;
}

export function namedBudgetQuestion(question: string) {
  const words = labelWords(question);
  const explicit =
    /^(?:cuant[oa]s?\b|como\b|cual\b|que\b|muestrame\b|ver\b).*?\bpresupuesto\s+(?:llamado\s+)?(.+)$/
      .exec(words);
  const implied =
    /^cuanto (?:he consumido|consumi|he usado|use) (?:de|en) (.+) y cuanto (?:me )?queda$/
      .exec(words);
  const candidate = explicit?.[1] ?? implied?.[1];
  if (!candidate) return null;
  const name = candidate.replace(/\s+y cuanto (?:me )?queda$/, "").replace(
    /\s+(?:(este mes|mes pasado|este ano|esta semana)|(?:en|durante) (este mes|el mes pasado|este ano|esta semana))$/,
    "",
  ).trim();
  return name && name !== "mensual" && name.length <= 100 ? name : null;
}

export function expectedPaymentQuestion(question: string) {
  const match =
    /^(?:marca(?:r|me)?\s+(?:como\s+)?(?:pagad[oa]|resuelt[oa])\s+|(?:confirma|resuelve)(?:\s+el)?\s+pago\s+esperado\s+(?:de\s+)?)(?:(?:mi|el|la)\s+)?(.+)$/
      .exec(labelWords(question));
  if (!match) return null;
  const text = match[1].replace(/\s+(?:de\s+)?este mes$/, "").trim();
  return text && text.length <= 100
    ? { texto: text, esteMes: /\beste mes$/.test(match[1]) }
    : null;
}

const registrationVerbs = [
  "gaste",
  "pague",
  "compre",
  "cobre",
  "recibi",
] as const;

export function normalizeDictationWord(
  word: string,
  vocabulary: readonly string[] = registrationVerbs,
): string {
  if (word === "fastd" && vocabulary === registrationVerbs) return "gaste";
  if (word.length < 4 || vocabulary.includes(word)) return word;
  const limit = word.length < 6 ? 1 : 2;
  const matches = vocabulary
    .filter((candidate) => Math.abs(candidate.length - word.length) <= limit)
    .map((candidate) => ({
      candidate,
      distance: editDistance(word, candidate),
    }))
    .filter(({ distance }) => distance <= limit)
    .sort((a, b) => a.distance - b.distance);
  return matches[0] && matches[0].distance !== matches[1]?.distance
    ? matches[0].candidate
    : word;
}

export const insightRoute = (question: string) =>
  insightQuestion(question, normalizeDictationWord);

const subscriptionWords = [
  "cuales", "cuanto", "muestrame", "tengo", "suscripcion", "suscripciones",
  "pagos", "recurrentes", "fijos", "recurrencias",
] as const;
const subscriptionSubject =
  "(?:suscripcion(?:es)?|pagos? (?:recurrentes?|fijos?)|recurrencias?)";
const subscriptionRead = new RegExp(
  `^(?:(?:que |cuales son )?(?:(?:mi|mis|los|las) )?${subscriptionSubject}(?: (?:tengo|activ[oa]s?))?|(?:muestrame|lista|listar|dame|ver|quiero ver) (?:(?:mi|mis|los|las) )?${subscriptionSubject}|cuanto pago (?:al mes )?en (?:mis )?${subscriptionSubject})(?: al mes)?$`,
);

export function subscriptionQuestion(question: string): boolean {
  const words = labelWords(question);
  return subscriptionRead.test(words) ||
    subscriptionRead.test(words.split(" ").map((word) =>
      normalizeDictationWord(word, subscriptionWords)
    ).join(" "));
}

export function compoundExpenseQuestion(input: Input) {
  const [first, second, ...rest] = labelWords(input.conversacion.at(-1)!.texto)
    .split(/ y (?=(?:como|en que|cual|que|dame|muestrame|top)\b)/);
  if (!second || rest.length) return null;
  for (const [rankingText, insightText] of [[first, second], [second, first]]) {
    const ranking = expenseRanking({
      ...input,
      conversacion: [{ rol: "usuario", texto: rankingText }],
    });
    const insight = insightRoute(insightText);
    if (ranking && insight) return { ranking, insight };
  }
  return null;
}

export function namedGoalRemaining(question: string) {
  const name = /^(?:cuanto (?:me )?falta|cuanto (?:me )?queda) para (?:(?:llegar a|alcanzar|completar) )?(?:mi|la) meta (.+)$/
    .exec(labelWords(question))?.[1];
  return text(name, 100) ? name : null;
}

export function budgetChipCategory(input: Input) {
  const name = /^crear presupuesto para (.+)$/
    .exec(labelWords(input.conversacion.at(-1)!.texto))?.[1];
  if (!name) return;
  const matches = input.catalogos.categorias.filter(({ nombre }) =>
    labelWords(nombre) === name
  );
  return matches.length === 1 ? matches[0] : undefined;
}

export function movementQuestion(input: Input) {
  let words = labelWords(input.conversacion.at(-1)!.texto)
    .replace(/^y /, "")
    .replace(/^(?:puedes (?:decirme|mostrarme)|dime) /, "")
    .replace(/^en gaste /, "en que gaste ");
  const periods = {
    hoy: "hoy",
    "esta semana": "esta_semana",
    "este mes": "este_mes",
    "mes pasado": "mes_pasado",
    "este ano": "este_anio",
    "ultimos 30 dias": "ultimos_30_dias",
  };
  const relative = / (hoy|esta semana|este mes|(?:el )?mes pasado|este ano|(?:(?:en )?los )?ultimos 30 dias)$/.exec(words);
  const named = new RegExp(` (?:en|de) (${months.join("|")})(?: (?:de )?(\\d{4}))?$`).exec(words);
  let periodo: string | { desde: string; hasta: string } | undefined;
  let when = "";
  if (relative) {
    const period = relative[1].replace(/^(?:el |(?:en )?los )/, "");
    periodo = periods[period as keyof typeof periods];
    when = ({
      hoy: "hoy", esta_semana: "esta semana", este_mes: "este mes",
      mes_pasado: `en ${months[(new Date(input.fecha_local).getUTCMonth() + 11) % 12]}`,
      este_anio: "este año",
      ultimos_30_dias: "en los últimos 30 días",
    })[String(periodo)] ?? "";
    words = words.slice(0, relative.index);
  } else if (named) {
    const month = months.indexOf(named[1]);
    const current = new Date(input.fecha_local);
    const year = named[2] ? Number(named[2]) :
      current.getUTCFullYear() - Number(month > current.getUTCMonth());
    if (year < 1900 || year > 9999) return null;
    periodo = {
      desde: new Date(Date.UTC(year, month, 1)).toISOString().slice(0, 10),
      hasta: new Date(Date.UTC(year, month + 1, 0)).toISOString().slice(0, 10),
    };
    when = `en ${named[1]}${named[2] ? ` de ${year}` : ""}`;
    words = words.slice(0, named.index);
  }
  const use = /^(cuantas veces) (\S+) (.+)$/.exec(words);
  const match = /^(.+?) (?:con|en) (.+)$/.exec(words);
  const intent = use ? use[1] :
    match?.[1].split(" ").map((word) => normalizeDictationWord(word, [
      "cuanto", "cuantos", "cuantas", "movimientos", "muestrame", "gastos", "ingresos",
      "transferencias", "compras", "pagos", "pague", "gaste",
    ])).join(" ");
  const scope = (use ? use[3] : match?.[2])?.replace(/^(?:mis?|la|el|una) /, "");
  if (!scope || !intent || (use && !["use", "utilice"].includes(use[2]))) return null;
  const list = /^(?:cuant[oa]s|muestrame|dame|lista|ver) (?:todos |todas )?(?:mis |los |las )?(movimientos|gastos|pagos|ingresos|transferencias|compras)(?: hice)?$/.exec(intent);
  const paid = /^(?:que pague|que compre)$/.test(intent);
  const spend = /^(?:en que gaste|que gaste|cuanto gaste|cuanto gasto)$/.test(intent);
  if (!list && !paid && !use && !spend) return null;
  const channel = includes(movementChannels, scope) ? scope : undefined;
  const kind = /^(?:tarjeta (?:de )?)?(credito|debito)$/.exec(scope)?.[1];
  const instrumento = kind ? (kind === "credito" ? "tarjeta_credito" : "tarjeta_debito") :
    scope === "efectivo" ? "efectivo" : undefined;
  const name = scope.replace(/^(?:cuenta|tarjeta) (?:de )?/, "");
  const exactAccounts = input.catalogos.cuentas.filter(({ nombre }) => labelWords(nombre) === scope);
  const accounts = exactAccounts.length ? exactAccounts :
    input.catalogos.cuentas.filter(({ nombre }) => labelWords(nombre) === name);
  const account = !channel && !instrumento && accounts.length === 1 ? accounts[0] : undefined;
  if (!account && !channel && !instrumento) return null;
  const filters = {
    ...(periodo && { periodo }),
    ...(channel && { canal_pago: channel }),
    ...(instrumento && { instrumento }),
    ...(account && { cuenta_id: account.id }),
  };
  if (spend) {
    if (instrumento !== "tarjeta_credito" && account?.tipo !== "tarjeta_credito") return null;
    const cards = input.catalogos.cuentas.filter(({ tipo }) => tipo === "tarjeta_credito");
    return {
      name: "resumen_gastos" as const,
      args: {
        ...(account || cards.length === 1
          ? { cuenta_id: (account ?? cards[0]).id }
          : { instrumento }),
        periodo: periodo ?? "este_mes",
        agrupar_por: "categoria",
      },
      card: "resumen_gastos",
      route: "analysis",
    };
  }
  const type = list?.[1];
  const tipo = paid || type === "gastos" || type === "compras" || type === "pagos"
    ? "gasto" : type === "ingresos" ? "ingreso" : type === "transferencias" ? "transferencia" : "todos";
  return {
    name: "buscar_movimientos" as const,
    args: { ...filters, tipo, limite: 20 },
    card: "lista_movimientos",
    scope: account?.nombre ?? (channel ? (channel === "yape" ? "Yape" : "Plin") :
      instrumento === "efectivo" ? "efectivo" :
      instrumento === "tarjeta_debito" ? "las cuentas vinculadas a tus tarjetas de débito" : "tu tarjeta de crédito"),
    when,
    route: "movements/history",
  };
}

export function expenseRanking(input: Input) {
  const question = labelWords(input.conversacion.at(-1)!.texto).replace(
    /\b((?:mas|que|donde) )([a-z]+)(?= mas\b| (?:hoy|este|del|el|mes|esta|en)\b|$)/g,
    (_, prefix, verb) =>
      prefix + normalizeDictationWord(verb, ["gaste", "gasto"]),
  );
  const coin = / en (soles|dolares|pen|usd)$/.exec(question);
  const words = coin ? question.slice(0, coin.index) : question;
  const range =
    "(hoy|este mes|del mes|el mes pasado|mes pasado|esta semana|este ano|en los ultimos 30 dias)";
  const top = words.match(
    new RegExp(
      `^(?:(?:dame el |muestrame el )?top(?: (20|1[0-9]|[1-9]))? |(?:quiero|dame|muestrame) (?:los|las) (20|1[0-9]|[1-9]) )(comercios|categorias|cuentas)(?: (?:donde mas gaste|en las que mas gaste|con mas gasto))?(?: ${range})?$`,
    ),
  );
  const group = words.match(
    new RegExp(
      `^(?:en que (comercios?|categorias?) (?:gasto|gaste) mas|cual (?:es|fue) (?:el comercio|la categoria) (?:donde|en (?:el|la) que) (?:gasto|gaste) mas)(?: ${range})?$`,
    ),
  );
  const grouped = words.match(
    new RegExp(
      `^(?:(todos|todas) (?:los |las )?(comercios|categorias|cuentas)|categorias y (subcategorias)|que (categorias) (?:gasto|gaste) mas)(?: ${range})?$`,
    ),
  );
  const movement = words.match(
    new RegExp(
      `^(?:cual (?:es|fue) mi (?:gasto mas grande|mayor gasto)|cual (?:es|fue) mi gasto mayor)(?: ${range})?$`,
    ),
  );
  if (!top && !group && !grouped && !movement) return null;
  const when = top?.[4] ?? group?.[2] ?? grouped?.[5] ?? movement?.[1];
  const periodo = when === "hoy"
    ? "hoy"
    : when?.includes("pasado")
    ? "mes_pasado"
    : when === "esta semana"
    ? "esta_semana"
    : when === "este ano"
    ? "este_anio"
    : when?.includes("30 dias")
    ? "ultimos_30_dias"
    : "este_mes";
  const moneda = coin
    ? (coin[1] === "dolares" || coin[1] === "usd" ? "USD" : "PEN")
    : input.catalogos.moneda;
  if (movement) {
    return {
      name: "buscar_movimientos" as const,
      args: { periodo, moneda, tipo: "gasto", orden: "monto_desc", limite: 1 },
      card: "lista_movimientos",
      route: "movements/history",
    };
  }
  const pluralGroup = top?.[3] ?? grouped?.[2];
  const agrupar_por = pluralGroup === "categorias" || grouped?.[3] ||
      grouped?.[4] || group?.[1]?.startsWith("categoria") ||
      words.startsWith("cual") && words.includes("la categoria")
    ? "categoria"
    : pluralGroup === "cuentas"
    ? "cuenta"
    : "comercio";
  const limit = top?.[1] ?? top?.[2];
  return {
    name: "resumen_gastos" as const,
    args: {
      periodo,
      moneda,
      agrupar_por,
      ...(limit && { limite: Number(limit) }),
      ...(grouped?.[1] && { limite: 20 }),
      ...(grouped?.[3] && { subcategorias: true }),
    },
    card: "resumen_gastos",
    route: "analysis",
  };
}

const allowedKeys = (value: Record<string, unknown>, keys: readonly string[]) =>
  Object.keys(value).every((key) => keys.includes(key));

function catalog<T extends Catalog>(
  items: unknown,
  parse: (entry: Record<string, unknown>, base: Catalog) => T | null,
) {
  if (!Array.isArray(items) || items.length > 100) return null;
  const output: T[] = [];
  const seen = new Set<string>();
  for (const entry of items) {
    if (
      !record(entry) || !id(entry.id) || !text(entry.nombre, 120) ||
      seen.has(entry.id)
    ) return null;
    const parsed = parse(entry, { id: entry.id, nombre: entry.nombre });
    if (!parsed) return null;
    output.push(parsed);
    seen.add(parsed.id);
  }
  return output;
}

export function parseRequest(value: unknown): AgentRequest | null {
  if (
    !record(value) ||
    !allowedKeys(value, [
      "conversacion",
      "pantalla",
      "fecha_local",
      "zona_horaria",
      "catalogos",
      "ronda",
      "imagen",
      "adjuntos",
    ]) ||
    !Array.isArray(value.conversacion) || value.conversacion.length < 1 ||
    value.conversacion.length > 12 ||
    !includes(screens, value.pantalla) || !date(value.fecha_local) ||
    value.fecha_local < "1900-01-01" || value.fecha_local > "9998-12-31" ||
    typeof value.zona_horaria !== "string" || value.zona_horaria.length > 80 ||
    !/^[a-zA-Z][a-zA-Z0-9_+/-]*$/.test(value.zona_horaria) ||
    !record(value.catalogos)
  ) return null;
  try {
    new Intl.DateTimeFormat("es-PE", { timeZone: value.zona_horaria });
  } catch {
    return null;
  }
  const messages: Message[] = [];
  for (const item of value.conversacion) {
    if (
      !record(item) ||
      !allowedKeys(item, ["rol", "texto", "bloques_resumen"]) ||
      (item.rol !== "usuario" && item.rol !== "asistente") ||
      typeof item.texto !== "string" ||
      !text(item.texto.replace(/\r?\n/g, " "), 1200)
    ) return null;
    const summaries = item.bloques_resumen;
    if (
      summaries !== undefined &&
      (item.rol !== "asistente" || !Array.isArray(summaries) ||
        summaries.length > 8 ||
        !summaries.every((summary: unknown) => text(summary, 180)))
    ) return null;
    messages.push({
      rol: item.rol,
      texto: item.texto,
      ...(summaries && { bloques_resumen: summaries }),
    });
  }
  if (messages.at(-1)?.rol !== "usuario") return null;
  const catalogs = value.catalogos;
  const plainCatalog = (entry: Record<string, unknown>, base: Catalog) =>
    allowedKeys(entry, ["id", "nombre"]) ? base : null;
  const cuentas = catalog(
    catalogs.cuentas,
    (entry, base) =>
      allowedKeys(entry, ["id", "nombre", "tipo", "alias_canal"]) &&
        (entry.alias_canal === undefined || text(entry.alias_canal, 120)) &&
        includes(accountTypes, entry.tipo)
        ? { ...base, tipo: entry.tipo, ...(typeof entry.alias_canal === "string" && { alias_canal: entry.alias_canal }) }
        : null,
  );
  const categorias = catalog(catalogs.categorias, plainCatalog);
  const comercios = catalog(catalogs.comercios, (entry, base) =>
    allowedKeys(entry, ["id", "nombre", "categoria_id"]) &&
      (entry.categoria_id === undefined || id(entry.categoria_id))
      ? { ...base, ...(typeof entry.categoria_id === "string" && { categoria_id: entry.categoria_id }) }
      : null
  );
  const monedas: unknown = catalogs.monedas;
  if (
    !allowedKeys(catalogs, [
      "cuentas",
      "categorias",
      "comercios",
      "monedas",
      "moneda",
    ]) ||
    !cuentas || !categorias || !comercios || !Array.isArray(monedas) ||
    monedas.length < 1 || monedas.length > 2 ||
    new Set(monedas).size !== monedas.length ||
    !monedas.every((m): m is Currency => includes(currencies, m))
  ) return null;
  const moneda = catalogs.moneda ??
    (monedas.includes("PEN") ? "PEN" : monedas[0]);
  if (!includes(monedas, moneda)) return null;

  const round = value.ronda;
  const imagen = value.imagen === undefined
    ? null
    : receiptImage(value.imagen, value.fecha_local);
  if (value.imagen !== undefined && (!imagen || imagen.mime === "application/pdf" ||
      round !== undefined || value.adjuntos !== undefined)) {
    return null;
  }
  let adjuntos: ReceiptImage[] | undefined;
  if (value.adjuntos !== undefined) {
    if (round !== undefined || !Array.isArray(value.adjuntos) ||
        value.adjuntos.length < 1 || value.adjuntos.length > maxReceiptAttachments) return null;
    adjuntos = [];
    for (const entry of value.adjuntos) {
      const attachment = receiptImage(entry, value.fecha_local);
      if (!attachment) return null;
      adjuntos.push(attachment);
    }
  }
  if (
    round !== undefined &&
    (!record(round) || !allowedKeys(round, ["turn_token", "resultados"]) ||
      typeof round.turn_token !== "string" ||
      !Array.isArray(round.resultados) || round.resultados.length > maxCalls)
  ) return null;
  return {
    ...(imagen && { imagen }),
    ...(adjuntos && { adjuntos }),
    input: {
      conversacion: messages,
      pantalla: value.pantalla,
      fecha_local: value.fecha_local,
      zona_horaria: value.zona_horaria,
      catalogos: { cuentas, categorias, comercios, monedas, moneda },
    },
    ...(round &&
      {
        ronda: {
          turn_token: round.turn_token as string,
          resultados: round.resultados as unknown[],
        },
      }),
  };
}

export function actionInput(input: Input): ActionInput {
  return {
    texto: input.conversacion.at(-1)!.texto,
    fecha_hoy: input.fecha_local,
    moneda: input.catalogos.moneda,
    cuentas: [...new Set(input.catalogos.cuentas.map(({ nombre }) => nombre))],
    categorias: [
      ...new Set(input.catalogos.categorias.map(({ nombre }) => nombre)),
    ],
    cuentas_detalle: input.catalogos.cuentas.map(({ nombre, tipo }) => ({
      nombre,
      tipo,
    })),
  };
}

const periodRange = {
  type: "OBJECT",
  properties: {
    desde: { type: "STRING", format: "date" },
    hasta: { type: "STRING", format: "date" },
  },
  required: ["desde", "hasta"],
};
const string = { type: "STRING" };
const enumeration = (values: readonly string[]) => ({
  ...string,
  enum: values,
});
const periodSchema = { anyOf: [periodRange, enumeration(keywords)] };
const int = (maximum: number) => ({ type: "INTEGER", minimum: 1, maximum });
const filters = {
  categoria_id: string,
  comercio_id: string,
  cuenta_id: string,
};
const coin = { moneda: enumeration(currencies) };

const tools = {
  ...insightTools,
  productos: {
    description:
      "Consulta productos de boletas por nombre o comercio. Compara precios unitarios. Solo cita cifras devueltas.",
    properties: {
      texto: string,
      modo: enumeration(["gasto", "precio", "comercio"]),
    },
    required: ["texto", "modo"],
  },
  resumen_gastos: {
    description: "Resume gastos y agrupaciones del usuario en un periodo.",
    properties: {
      periodo: periodSchema,
      ...coin,
      agrupar_por: enumeration(groups),
      ...filters,
      instrumento: enumeration(["tarjeta_credito"]),
      limite: int(20),
      subcategorias: { type: "BOOLEAN" },
    },
    required: ["periodo", "agrupar_por"],
  },
  buscar_movimientos: {
    description: "Cuenta y lista movimientos por canal de pago, instrumento, cuenta y periodo. Devuelve conteo completo, totales por tipo y moneda y hasta limite filas. Para un mes nombrado usa sus fechas desde y hasta.",
    properties: {
      texto: string,
      ...filters,
      ...coin,
      periodo: periodSchema,
      tipo: enumeration([...movementTypes, "todos"]),
      canal_pago: enumeration(movementChannels),
      instrumento: enumeration(movementInstruments),
      orden: enumeration(["monto_desc"]),
      limite: int(20),
    },
    required: ["limite"],
  },
  saldos: {
    description:
      "Consulta dinero disponible total por moneda, cuentas, tarjetas y patrimonio.",
    properties: {
      ...coin,
      cuenta_id: string,
      solo_tarjetas: { type: "BOOLEAN" },
    },
    required: [],
  },
  proximos_pagos: {
    description: "Consulta pagos esperados, vencimientos y cuotas próximos.",
    properties: {
      dias: int(90),
      periodo: periodSchema,
      texto: string,
      tipo: enumeration(["cuota"]),
    },
    required: ["dias"],
  },
  suscripciones: {
    description: "Lista las suscripciones y pagos recurrentes activos registrados en Kipu, con el costo mensual equivalente por moneda. Úsala para consultas sobre qué pagos fijos tiene el usuario o cuánto paga por ellos.",
    properties: {},
    required: [],
  },
  metas: {
    description: "Consulta las metas de ahorro y su avance.",
    properties: { estado: enumeration(goalStates), texto: string, solo_faltante: { type: "BOOLEAN" } },
    required: [],
  },
  presupuestos: {
    description: "Consulta el uso de los presupuestos.",
    properties: {
      periodo: periodSchema,
      texto: string,
      finalizados: { type: "BOOLEAN" },
    },
    required: [],
  },
  deudas: {
    description: "Consulta las deudas del usuario.",
    properties: { direccion: enumeration(debtDirections), texto: string },
    required: [],
  },
  flujo: {
    description: "Consulta ingresos, gastos y ahorro neto.",
    properties: { periodo: periodSchema },
    required: ["periodo"],
  },
  ayuda_app: {
    description: "Busca pasos verificados para usar Kipu.",
    properties: { tema: string },
    required: ["tema"],
  },
};

export type ToolName = keyof typeof tools | typeof projectionTool;
export type PhoneTool = Exclude<ToolName, "ayuda_app">;
export type Call = {
  id_llamada: string;
  herramienta: ToolName;
  argumentos: Record<string, unknown>;
};
export type ToolResult = {
  id_llamada: string;
  herramienta: ToolName;
  datos: Record<string, unknown>;
  legacyPaceCard?: true;
};
export const maxCalls = 4;
export const functionDeclarations = Object.entries(tools).map((
  [name, tool],
) => ({
  name,
  description: tool.description,
  parameters: {
    type: "OBJECT",
    properties: tool.properties,
    required: tool.required,
  },
}));

export function resolvePeriod(value: unknown, today: string) {
  if (record(value)) {
    return allowedKeys(value, ["desde", "hasta"]) && date(value.desde) &&
        date(value.hasta) && value.desde <= value.hasta
      ? { desde: value.desde, hasta: value.hasta }
      : null;
  }
  const local = new Date(today);
  const year = local.getUTCFullYear();
  const month = local.getUTCMonth();
  const day = local.getUTCDate();
  const iso = (m: number, d: number) =>
    new Date(Date.UTC(year, m, d)).toISOString().slice(0, 10);
  switch (value) {
    case "hoy":
      return { desde: today, hasta: today };
    case "este_mes":
      return { desde: iso(month, 1), hasta: iso(month + 1, 0) };
    case "mes_pasado":
      return { desde: iso(month - 1, 1), hasta: iso(month, 0) };
    case "esta_semana": {
      const monday = day - (local.getUTCDay() + 6) % 7;
      return { desde: iso(month, monday), hasta: iso(month, monday + 6) };
    }
    case "ultimos_30_dias":
      return { desde: iso(month, day - 29), hasta: today };
    case "este_anio":
      return { desde: iso(0, 1), hasta: iso(11, 31) };
    default:
      return null;
  }
}

export function parseCall(
  name: unknown,
  args: unknown,
  input: Input,
): Call | null {
  if (name === projectionTool) {
    const route = goalProjectionRoute(input.conversacion.at(-1)!.texto, input.fecha_local);
    return route && { id_llamada: crypto.randomUUID(), herramienta: name, argumentos: route.args };
  }
  if (
    typeof name !== "string" || !Object.hasOwn(tools, name) || !record(args)
  ) return null;
  const herramienta = name as keyof typeof tools;
  const tool = tools[herramienta];
  if (
    !allowedKeys(args, Object.keys(tool.properties)) ||
    !tool.required.every((key) => Object.hasOwn(args, key))
  ) return null;

  const catalogs = input.catalogos;
  const question = labelWords(input.conversacion.at(-1)!.texto);
  if (
    herramienta === "tendencia_gastos" &&
    !requestsExpenseTrend(question) &&
    insightRoute(question)?.name !== herramienta
  ) return null;
  const period = Object.hasOwn(args, "periodo")
    ? resolvePeriod(args.periodo, input.fecha_local)
    : undefined;
  const valid = {
    modo: () => includes(["gasto", "precio", "comercio"], args.modo),
    periodo: () => period !== null,
    moneda: () => includes(catalogs.monedas, args.moneda),
    agrupar_por: () => includes(groups, args.agrupar_por),
    categoria_id: () =>
      catalogs.categorias.some(({ id }) => id === args.categoria_id),
    comercio_id: () =>
      catalogs.comercios.some(({ id }) => id === args.comercio_id),
    cuenta_id: () => catalogs.cuentas.some(({ id }) => id === args.cuenta_id),
    texto: () => text(args.texto, 100),
    tipo: () =>
      herramienta === "proximos_pagos"
        ? args.tipo === "cuota" && !Object.hasOwn(args, "texto")
        : includes(movementTypes, args.tipo) || args.tipo === "todos",
    canal_pago: () => includes(movementChannels, args.canal_pago),
    instrumento: () => herramienta === "resumen_gastos"
      ? args.instrumento === "tarjeta_credito"
      : includes(movementInstruments, args.instrumento),
    orden: () =>
      args.orden === "monto_desc" && args.tipo === "gasto" &&
      includes(catalogs.monedas, args.moneda),
    limite: () => integer(args.limite, 1, 20),
    subcategorias: () =>
      typeof args.subcategorias === "boolean" &&
      args.agrupar_por === "categoria",
    dias: () => integer(args.dias, 1, 90),
    solo_tarjetas: () => typeof args.solo_tarjetas === "boolean",
    solo_faltante: () =>
      args.solo_faltante === true && args.texto === namedGoalRemaining(question),
    finalizados: () => typeof args.finalizados === "boolean",
    estado: () => includes(goalStates, args.estado),
    direccion: () => includes(debtDirections, args.direccion),
    tema: () => text(args.tema, 120),
  };
  if (!Object.keys(args).every((key) => valid[key as keyof typeof valid]())) {
    return null;
  }
  const expenseArgs = { ...args };
  if (herramienta === "resumen_gastos") {
    const count =
      /\b(?:top |los |las )([a-z0-9]+) (?:comercios|categorias|cuentas)\b/
        .exec(question)?.[1];
    const number = count && (/^\d+$/.test(count) ? Number(count) : [
      "un",
      "dos",
      "tres",
      "cuatro",
      "cinco",
      "seis",
      "siete",
      "ocho",
      "nueve",
      "diez",
      "once",
      "doce",
      "trece",
      "catorce",
      "quince",
      "dieciseis",
      "diecisiete",
      "dieciocho",
      "diecinueve",
      "veinte",
    ].indexOf(count === "una" || count === "uno" ? "un" : count) + 1);
    const all =
      /\b(?:todos|todas|todo)\b(?! (?:el|la) (?:mes|semana|ano|dia)\b)/
        .test(question);
    if (number && number > 0) {
      expenseArgs.limite = Math.min(20, number);
    } else if (all) expenseArgs.limite = 20;
    else if (!/^y\b/.test(question)) delete expenseArgs.limite;
    if (/\bsubcategorias?\b/.test(question)) {
      expenseArgs.agrupar_por = "categoria";
      expenseArgs.subcategorias = true;
    }
  }
  const onlyToday = herramienta === "resumen_gastos" &&
    /\bhoy\b/.test(question) &&
    !/\b(?:ayer|anteayer|semana|mes|ano|compara\w*|versus|contra)\b/.test(
      question,
    );
  return {
    id_llamada: crypto.randomUUID(),
    herramienta,
    argumentos: {
      ...expenseArgs,
      ...(period && {
        periodo: onlyToday ? resolvePeriod("hoy", input.fecha_local) : period,
      }),
    },
  };
}

type Validator = (value: unknown) => boolean;
type Shape = Record<string, Validator>;
const label: Validator = (value) => text(value, 120);
const currency: Validator = (value) => includes(currencies, value);
const color: Validator = nullable((value) =>
  typeof value === "string" && /^#[0-9a-f]{6}(?:[0-9a-f]{2})?$/i.test(value)
);
const paymentTypes = ["pago_esperado", "cuota", "tarjeta", "deuda"] as const;

const balance = { id, nombre: label, moneda: currency };
const productRow = {
  nombre: label,
  moneda: currency,
  total: nonnegative,
  promedio: nonnegative,
  minimo: nonnegative,
  cantidad: (value: unknown) =>
    typeof value === "number" && Number.isFinite(value) && value > 0 &&
    value <= Number.MAX_SAFE_INTEGER,
};
const shapes = {
  productos: {
    totales: { moneda: currency, total: nonnegative },
    productos: productRow,
    comercios: productRow,
  },
  resumen_gastos: {
    totales: { moneda: currency, total: nonnegative },
    total_periodo: { moneda: currency, total: nonnegative },
    filas: { id, nombre: label, color, moneda: currency, monto: nonnegative },
  },
  buscar_movimientos: {
    movimientos: {
      id,
      nombre: label,
      fecha: date,
      tipo: (value) => includes(movementTypes, value),
      moneda: currency,
      monto: nonnegative,
    },
  },
  saldos: {
    cuentas: { ...balance, saldo: signedMoney },
    tarjetas: {
      ...balance,
      disponible: nullable(signedMoney),
      deuda: nonnegative,
    },
    patrimonio: { moneda: currency, monto: signedMoney },
    disponible: { moneda: currency, monto: signedMoney },
  },
  proximos_pagos: {
    pagos: {
      ...balance,
      tipo: (value) => includes(paymentTypes, value),
      fecha: date,
      monto: nullable(nonnegative),
    },
  },
  suscripciones: {
    recurrencias: {
      ...balance,
      tipo: nullable((value) => includes(["gasto", "transferencia"], value)),
      frecuencia: label,
      fecha: date,
      monto: nullable(nonnegative),
      cuenta: nullable(label),
      aproximado: (value) => typeof value === "boolean",
    },
    totales: { moneda: currency, monto: nonnegative },
  },
  metas: {
    metas: {
      ...balance,
      estado: (value) => includes(goalStates, value),
      ahorrado: nonnegative,
      objetivo: positive,
    },
  },
  presupuestos: {
    presupuestos: {
      ...balance,
      consumido: nonnegative,
      limite: positive,
      desde: date,
      hasta: date,
    },
  },
  deudas: {
    deudas: {
      ...balance,
      direccion: (value) => includes(debtDirections, value),
      saldo_pendiente: nonnegative,
      proxima_fecha: nullable(date),
      proxima_cuota: nullable(nonnegative),
    },
  },
  flujo: {
    totales: {
      moneda: currency,
      ingresos: nonnegative,
      gastos: nonnegative,
      ahorro_neto: signedMoney,
    },
  },
} satisfies Record<Exclude<PhoneTool, InsightTool | typeof projectionTool>, Record<string, Shape>>;

function projectRow(row: unknown, shape: Shape) {
  if (!record(row)) return null;
  const fields: Record<string, unknown> = {};
  for (const [key, check] of Object.entries(shape)) {
    if (!check(row[key])) return null;
    fields[key] = row[key];
  }
  return fields;
}

export function parseResults(
  value: unknown[],
  calls: Call[],
): ToolResult[] | null {
  if (value.length !== calls.length) return null;
  const results: ToolResult[] = [];
  for (const call of calls) {
    if (call.herramienta === "ayuda_app") return null;
    const received = value.find((item) =>
      record(item) && item.id_llamada === call.id_llamada
    );
    if (
      !record(received) || received.herramienta !== call.herramienta ||
      !allowedKeys(received, ["id_llamada", "herramienta", "datos"]) ||
      !record(received.datos)
    ) return null;
    const datos: Record<string, unknown> = {};
    if (
      received.datos.error === "no_disponible" &&
      Object.keys(received.datos).length === 1
    ) {
      datos.error = received.datos.error;
    } else if (call.herramienta === projectionTool) {
      if (Object.keys(received.datos).length !== 0) return null;
    } else if (isInsightTool(call.herramienta)) {
      const insight = parseInsightResult(
        call.herramienta,
        received.datos,
        call.argumentos,
      );
      if (!insight) return null;
      Object.assign(datos, insight);
    } else {
      for (const [key, shape] of Object.entries(shapes[call.herramienta])) {
        const rows = received.datos[key];
        if (
          (key === "disponible" || key === "total_periodo") &&
          rows === undefined
        ) continue;
        const limit = key === "totales" || key === "patrimonio" ||
            key === "disponible" || key === "total_periodo"
          ? 2
          : call.herramienta === "buscar_movimientos"
          ? Number(call.argumentos.limite)
          : 20;
        if (!Array.isArray(rows) || rows.length > limit) return null;
        const projected = rows.map((row) => projectRow(row, shape));
        if (projected.some((row) => row === null)) return null;
        if (call.herramienta === "saldos" && key === "cuentas") {
          for (const [index, row] of rows.entries()) {
            const names: unknown = row.afiliadas;
            if (Array.isArray(names)) {
              projected[index]!.afiliadas = names.filter((name) => text(name, 120)).slice(0, 20);
            }
          }
        }
        if (key === "filas" && call.argumentos.subcategorias === true) {
          for (const [index, row] of rows.entries()) {
            if (row.subcategorias === undefined) continue;
            if (
              !Array.isArray(row.subcategorias) ||
              row.subcategorias.length > 100
            ) return null;
            const children = row.subcategorias.map((child: unknown) =>
              projectRow(child, shape)
            );
            if (
              children.some((child: Record<string, unknown> | null) =>
                child === null || child.moneda !== row.moneda
              )
            ) return null;
            projected[index]!.subcategorias = children;
          }
        }
        if (
          key === "disponible" &&
          (new Set(projected.map((row) => row?.moneda)).size !==
              projected.length ||
            (call.argumentos.moneda !== undefined &&
              projected.some((row) => row?.moneda !== call.argumentos.moneda)))
        ) return null;
        datos[key] = projected;
      }
      if (call.herramienta === "resumen_gastos") {
        if (call.argumentos.instrumento === "tarjeta_credito" &&
          received.datos.instrumento === call.argumentos.instrumento) {
          datos.instrumento = received.datos.instrumento;
        }
        datos.agrupacion = call.argumentos.agrupar_por;
        if (call.argumentos.comercio_id && Array.isArray(received.datos.categorias_comercio)) {
          const categories = received.datos.categorias_comercio;
          if (categories.length > 2 || !categories.every(id)) return null;
          datos.categorias_comercio = categories;
        }
        if (call.argumentos.limite !== undefined) {
          datos.limite = call.argumentos.limite;
        }
      }
      if (call.herramienta === "metas" && call.argumentos.solo_faltante === true) {
        const rows = received.datos.metas as Record<string, unknown>[];
        const goals = datos.metas as Record<string, unknown>[];
        for (const [index, row] of rows.entries()) {
          if (nonnegative(row.faltante)) goals[index].faltante = row.faltante;
        }
      }
      if (call.herramienta === "suscripciones") {
        const count = received.datos.total_recurrencias;
        const length = (datos.recurrencias as unknown[]).length;
        if (!integer(count, length, length === 20 ? Number.MAX_SAFE_INTEGER : length)) return null;
        datos.total_recurrencias = count;
      }
      if (call.herramienta === "saldos") {
        for (const key of ["cuentas", "tarjetas"]) {
          const count = received.datos[`total_${key}`];
          if (count === undefined || count === null) continue;
          const length = (datos[key] as unknown[]).length;
          if (!integer(count, length, length === 20 ? 10_000 : length)) {
            return null;
          }
          datos[`total_${key}`] = count;
        }
      }
      if (
        call.herramienta === "buscar_movimientos" &&
        received.datos.total_movimientos !== undefined
      ) {
        const count = received.datos.total_movimientos;
        const rows = received.datos.totales_por_tipo;
        const listed = (datos.movimientos as unknown[]).length;
        if (
          !integer(count, listed, Number.MAX_SAFE_INTEGER) ||
          listed !== Math.min(count, Number(call.argumentos.limite)) ||
          !Array.isArray(rows) || rows.length > movementTypes.length * currencies.length
        ) return null;
        const totals = rows.map((row) => projectRow(row, {
          tipo: (value) => includes(movementTypes, value),
          moneda: currency,
          cantidad: (value) => integer(value, 1, count),
          total: nonnegative,
        }));
        if (totals.some((row) => row === null) ||
          new Set(totals.map((row) => `${row?.tipo}/${row?.moneda}`)).size !== totals.length ||
          totals.reduce((sum, row) => sum + Number(row?.cantidad), 0) !== count
        ) return null;
        datos.total_movimientos = count;
        datos.totales_por_tipo = totals;
        if (label(received.datos.instrumento_nombre)) {
          datos.instrumento_nombre = received.datos.instrumento_nombre;
        }
      }
      if (
        call.herramienta === "buscar_movimientos" &&
        call.argumentos.orden === "monto_desc" &&
        received.datos.orden === "monto_desc"
      ) {
        datos.orden = "monto_desc";
      }
      if (
        call.herramienta === "proximos_pagos" &&
        call.argumentos.tipo === "cuota" &&
        received.datos.solo_cuotas === true
      ) {
        if (
          (datos.pagos as Array<{ tipo: string }>).some((row) =>
            row.tipo !== "cuota"
          )
        ) {
          return null;
        }
        datos.solo_cuotas = true;
      }
    }
    const legacyPace = call.herramienta === "ritmo_mes" &&
      Array.isArray(received.datos.meses) && received.datos.meses.length > 0;
    results.push({
      id_llamada: call.id_llamada,
      herramienta: call.herramienta,
      datos,
      ...(legacyPace && { legacyPaceCard: true as const }),
    });
  }
  return results;
}
