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

export async function loadHelp(
  directory = new URL("./help/", import.meta.url),
) {
  const articles = new Map<string, Article>();
  const files: string[] = [];
  for await (const entry of Deno.readDir(directory)) {
    if (
      entry.isFile && entry.name !== "README.md" && entry.name.endsWith(".md")
    ) files.push(entry.name);
  }
  for (const file of files.sort()) {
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
