import { labelWords } from "../_shared/movement-ai.ts";
import { id, text } from "./contract.ts";
import { allowedRoute } from "./routes.ts";

export type Article = {
  id: string;
  titulo: string;
  ruta_destino: string;
  palabras_clave: string[];
  pasos: string[];
};

function article(markdown: string): Article | null {
  const [, front, body] =
    /^\uFEFF?---\r?\n([\s\S]*?)\r?\n---\r?\n([\s\S]*)$/.exec(markdown) ?? [];
  if (!front) return null;
  const keys = [
    ...front.matchAll(/^(id|titulo|ruta_destino|palabras_clave):[ \t]*(.*)$/gm),
  ];
  if (keys.length !== 4 || new Set(keys.map((key) => key[1])).size !== 4) {
    return null;
  }
  const unquote = (value: string) =>
    value.trim().replace(/^(["'])(.*)\1$/, "$2");
  const fields = Object.fromEntries(
    keys.map(([, key, value]) => [key, unquote(value)]),
  );
  const palabras_clave = fields.palabras_clave
    ? fields.palabras_clave.replace(/^\[|\]$/g, "").split(",").map(unquote)
    : [...front.matchAll(/^ +-\s+(.+)$/gm)].map(([, value]) => unquote(value));
  const pasos = body.trim().split(/\r?\n/).filter((line) => line.trim()).map(
    (line, i) => {
      const prefix = String(i + 1) + ". ";
      return line.startsWith(prefix) ? line.slice(prefix.length).trim() : "";
    },
  );
  if (
    !id(fields.id) || !text(fields.titulo, 120) ||
    !allowedRoute(fields.ruta_destino) ||
    palabras_clave.length < 1 || palabras_clave.length > 20 ||
    !palabras_clave.every((word) => text(word, 80)) ||
    pasos.length < 1 || pasos.length > 10 ||
    !pasos.every((step) => text(step, 250))
  ) return null;
  return {
    id: fields.id,
    titulo: fields.titulo,
    ruta_destino: fields.ruta_destino,
    palabras_clave,
    pasos,
  };
}

// The deployed Edge Runtime allows direct bundled asset reads but has no readdir.
export const helpArticles = [
  "alias-comercios",
  "analisis",
  "anular-movimiento",
  "aportar-meta",
  "calendario",
  "cambiar-categoria-movimiento",
  "captura-notificaciones",
  "categorias",
  "compra-en-cuotas",
  "crear-cuenta",
  "crear-meta",
  "crear-presupuesto",
  "crear-suscripcion",
  "exportar-borrar-datos",
  "importar-estado-cuenta",
  "notificaciones",
  "pagar-tarjeta",
  "planes-premium",
  "proximos-vencimientos",
  "recordar-categoria-comercio",
  "registrar-deuda",
  "registrar-movimiento",
  "registrar-por-texto",
  "registrar-por-voz",
  "registrar-tarjeta-credito",
  "registrar-tarjeta-debito",
  "registrar-tarjeta",
  "tema-perfil",
  "transferir-entre-cuentas",
] as const;

export async function loadHelp(
  directory = new URL("./help/", import.meta.url),
) {
  const articles = new Map<string, Article>();
  for (const id of helpArticles) {
    const file = id + ".md";
    const value = article(
      await Deno.readTextFile(new URL(encodeURIComponent(file), directory)),
    );
    if (!value || articles.has(value.id)) {
      throw new Error("Artículo de ayuda inválido: " + file);
    }
    articles.set(value.id, value);
  }
  return [...articles.values()];
}

const ignored = new Set(
  "como quiero puedo kipu app en para alta agregar anadir crear nueva nuevo registrar de mi una un la el los las"
    .split(" "),
);

export function lookupHelp(articles: Article[], topic: string) {
  const query = labelWords(topic);
  const terms = [
    ...new Set(
      query.split(" ").filter((word) => word.length > 2 && !ignored.has(word)),
    ),
  ];
  const scored = articles.map((item) => {
    const labels = [item.id, item.titulo, ...item.palabras_clave].map(
      labelWords,
    );
    const words = new Set(labels.join(" ").split(" "));
    const overlap = terms.filter((word) => words.has(word)).length;
    const matches = labels.filter((label) =>
      label.length > 2 && (" " + query + " ").includes(" " + label + " ")
    );
    const score = terms.length === 0
      ? 0
      : labels.includes(query)
      ? 100
      : overlap
      ? overlap +
        Math.max(0, ...matches.map((match) => match.split(" ").length))
      : 0;
    return { score, item };
  }).filter(({ score }) => score > 0).sort((a, b) => b.score - a.score);
  return scored.filter(({ score }) => score === scored[0].score).slice(0, 3)
    .map(({ item }) => item);
}

export function appHelpArticles(articles: Article[], question: string) {
  const query = labelWords(question);
  const ask =
    /^(?:como(?: hago para)?|(?:a )?donde|que (?:hago|debo hacer) para)\s+/
      .exec(query);
  if (!ask) return null;
  const task = query.slice(ask[0].length).replace(
    /^(?:puedo|se|debo|puede|podria) /,
    "",
  );
  const matches = lookupHelp(articles, task);
  const procedural =
    /^(?:veo|ver|abro|abrir|entro|entrar|encuentro|encontrar|esta|estan|consulto|consultar|reviso|revisar|agrego|agregar|anado|anadir|creo|crear|registro|registrar|configuro|configurar|cambio|cambiar|edito|editar|activo|activar|desactivo|desactivar|importo|importar|exporto|exportar|elimino|eliminar|anulo|anular|pago|pagar|aporto|aportar|transfiero|transferir)\b/;
  const namesApp = /\b(?:en|desde|de) (?:kipu|la app|la aplicacion)\b/.test(
    query,
  );
  return procedural.test(task) && (matches.length > 0 || namesApp)
    ? matches
    : null;
}
