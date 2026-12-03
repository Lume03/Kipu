import { labelWords } from "../_shared/movement-ai.ts";
import { type Input, positive } from "./contract.ts";
import { minorAmount } from "./goal_projection.ts";

const budgetLead = /^(?:(?:no (?:quiero|debo)|quisiera no) gastar mas de|(?:quisiera|quiero) gastar (?:como )?maximo|(?:ponme|pon) un limite de|(?:(?:crea(?:me|r)? )?(?:un )?)presupuesto de)\b/;
const amount = "(?:(s/\\.?|pen|usd|\\$)\\s*)?(\\d+(?:[.,]\\d+)*)(?:\\s*(soles?|dolares?|pen|usd))?";
const standard = new RegExp(`${budgetLead.source} ${amount} (?:en|para) (.+)$`);
const reverse = new RegExp(`^limita mis gastos de (.+?) a ${amount}$`);
const period = /\s+(?:(?:al|a la|por|cada) (dia|semana|quincena|mes)|(diario|semanal|quincenal|mensual))(?=\s|$)/g;
const periods: Record<string, string> = {
  dia: "diario",
  semana: "semanal",
  quincena: "quincenal",
  mes: "mensual",
};

export function budgetIntent(words: string) {
  return budgetLead.test(words) ||
    /^(?:limita mis gastos de|(?:quiero|quisiera|necesito) (?:un presupuesto|poner un limite))\b/.test(words);
}

export function budgetMerchantScope(input: Input, category: string) {
  const question = labelWords(input.conversacion.at(-1)!.texto);
  const categoryId = input.catalogos.categorias.find(({ nombre }) => nombre === category)?.id;
  if (!categoryId) return;
  const target = question.replace(/ (?:al|a la|por|cada) (?:dia|semana|quincena|mes)$/, "");
  const matches = input.catalogos.comercios.filter((merchant) =>
    merchant.categoria_id === categoryId &&
    ["en", "para", "de"].some((cue) =>
      target.endsWith(` ${cue} ${labelWords(merchant.nombre)}`)
    )
  );
  if (matches.length === 1) return matches[0].nombre;
}

export function budgetRequest(input: Input) {
  const phrase = input.conversacion.at(-1)!.texto.normalize("NFD")
    .replace(/\p{M}/gu, "").toLowerCase().replace(/[¿?¡!«»"]/g, "")
    .trim().replace(/\.$/, "");
  const cadence = [...phrase.matchAll(period)];
  if (cadence.length > 1) return;
  const stripped = phrase.replace(period, "").replace(/\s+/g, " ");
  const match = standard.exec(stripped);
  const reversed = match ? null : reverse.exec(stripped);
  if (!match && !reversed) return;
  const [prefix, raw, suffix, target] = match?.slice(1) ??
    [reversed![2], reversed![3], reversed![4], reversed![1]];
  const minor = minorAmount(raw);
  const limite = minor === undefined ? null : minor / 100;
  if (!positive(limite) || /\b(?:llamad[oa]|desde|hasta)\b/.test(target)) return;
  const key = labelWords(target);
  const { categorias, comercios } = input.catalogos;
  const category = categorias.filter(({ nombre }) => labelWords(nombre) === key);
  const merchant = comercios.filter(({ nombre }) => labelWords(nombre) === key);
  const [entity] = merchant;
  // Older phones omit the catalog mapping for the seeded Rappi merchant.
  const categoryId = entity?.categoria_id ??
    (entity?.id === "00000000-0000-0000-0001-000000000015"
      ? "00000000-0000-0000-0000-000000000106"
      : undefined);
  const scoped = category.length === 0 && merchant.length === 1;
  const matched = category.length === 1 && merchant.length === 0 ? category[0]
    : scoped ? categorias.find(({ id }) => id === categoryId)
    : key === "taxi" && !category.length && !merchant.length
    ? categorias.find(({ nombre }) => labelWords(nombre) === "taxi y movilidad por aplicativo")
    : undefined;
  const currency = prefix ?? suffix;
  return {
    merchant: scoped ? entity.nombre : undefined,
    category: matched?.nombre,
    currency: currency && /usd|\$|dolar/.test(currency) ? "USD" : "PEN",
    draft: matched && {
      nombre: [...matched.nombre].slice(0, 60).join(""),
      categorias: [matched.nombre],
      limite,
      periodo: periods[cadence[0]?.[1]] ?? cadence[0]?.[2] ?? "mensual",
      fecha_inicio: null,
      confianza: 1,
    },
  };
}
