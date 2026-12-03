import { date } from "../_shared/movement-ai.ts";

export const projectionTool = "simular_meta";
const months =
  "enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre"
    .split(" ");
const monthName = new RegExp(
  `\\b(?:en|para|antes de|hasta) (?:el )?(?:(\\d{1,2}) de )?(${
    months.join("|")
  }|setiembre)(?: (?:de(?:l)? )?(\\d{4}))?\\b`,
);
const numericDate =
  /\b(?:en|para|hasta|antes de) (?:el )?(\d{4}-\d{2}-\d{2}|\d{1,2}\/\d{1,2}\/\d{4})\b/;
const installment =
  /(?:^|\s)(?:(s\/\.?|pen|usd|us\$|\$)\s*)?([+-]?\d+(?:[.,]\d+)*)(?:\s*(soles?|dolares?|pen|usd))?\s+(?:al mes|por mes|cada mes|mensuales?\b|mensualmente\b)/;

export function minorAmount(raw: string): number | undefined {
  // Accept decimal comma or point and consistent thousands grouping.
  const normalized = /^\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?$/.test(raw)
    ? raw.replaceAll(",", "")
    : /^\d{1,3}(?:\.\d{3})+(?:,\d{1,2})?$/.test(raw)
    ? raw.replaceAll(".", "")
    : raw;
  if (!/^\d+(?:[.,]\d{1,2})?$/.test(normalized)) return undefined;
  const [whole, cents = ""] = normalized.split(/[.,]/);
  const minor = Number(whole) * 100 + Number(cents.padEnd(2, "0"));
  return minor > 0 && minor <= 99_999_999_999 ? minor : undefined;
}

function deadline(
  phrase: string,
  today: string,
): { start: number; iso?: string } | null {
  const numeric = numericDate.exec(phrase);
  if (numeric) {
    const parts = numeric[1].split("/");
    const iso = parts.length === 3
      ? `${parts[2]}-${parts[1].padStart(2, "0")}-${parts[0].padStart(2, "0")}`
      : numeric[1];
    return { start: numeric.index, iso: date(iso) ? iso : undefined };
  }
  const named = monthName.exec(phrase);
  if (!named) return null;
  const month = named[2] === "setiembre" ? 9 : months.indexOf(named[2]) + 1;
  let year = Number(named[3] ?? today.slice(0, 4));
  const iso = () => {
    const day = named[1] ??
      String(new Date(Date.UTC(year, month, 0)).getUTCDate());
    return `${year}-${String(month).padStart(2, "0")}-${day.padStart(2, "0")}`;
  };
  if (!named[3] && iso() < today) year++;
  return { start: named.index, iso: date(iso()) ? iso() : undefined };
}

/** Only extracts user inputs. Reserves, monthly installments and results stay on the phone. */
export function goalProjectionRoute(question: string, today: string) {
  const phrase = question.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase()
    .replace(/[¿?¡!«»"]/g, "").replace(/\s+/g, " ").trim();
  if (
    !/\bmeta\b/.test(phrase) ||
    !/\b(?:cuando|en cuanto tiempo|cuantos meses|cuanto (?:debo|tengo que|necesito|deberia) (?:ahorrar|aportar)|simul\w*)\b/
      .test(phrase)
  ) return null;
  if (
    !/\b(?:ahorr\w*|aport\w*|lleg\w*|alcanz\w*|cumpl\w*|simul\w*)\b/.test(
      phrase,
    )
  ) return null;
  const target = deadline(phrase, today);
  const prefix = target ? phrase.slice(0, target.start) : phrase;
  const name =
    /\bmeta\b(?: de\b)?\s*(.*?)(?=\s*\b(?:si|ahorrando|aportando|con un aporte|para llegar|para alcanzar)\b|$)/
      .exec(prefix)?.[1]?.trim().replace(/[,.]+$/, "");
  const args: Record<string, unknown> = {};
  if (name) args.texto = name;
  const amount = installment.exec(phrase);
  if (amount && !target) {
    const minor = minorAmount(amount[2]);
    if (minor !== undefined) args.aporte_menor = minor;
    const currency = amount[1] ?? amount[3];
    if (currency) args.moneda = /usd|\$|dolar/.test(currency) ? "USD" : "PEN";
  } else if (target?.iso && !amount) args.fecha_objetivo = target.iso;
  return { name: projectionTool, args } as const;
}
