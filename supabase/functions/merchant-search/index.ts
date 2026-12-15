import { createMerchantLogoSyncHandler } from "../merchant-logo-sync/index.ts";
import { createLogoStore } from "../merchant-logo-sync/store.ts";

export type Candidate = {
  name: string;
  domain: string;
  logo_url: string | null;
  alreadyInCatalog?: boolean;
  merchantId?: string;
  query?: string;
};
export const normalizeQuery = (v: string) =>
  v.normalize("NFKC").trim().replace(/\s+/g, " ").toLowerCase();
const DOMAIN_REGEX =
  /^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$/;
const MULTI_PART_TLDS = new Set([
  "com.pe",
  "org.pe",
  "edu.pe",
  "gob.pe",
  "net.pe",
  "com.br",
  "com.co",
  "com.mx",
  "com.ar",
  "com.ec",
  "com.bo",
  "com.py",
  "com.uy",
  "com.au",
  "co.uk",
  "co.za",
  "co.kr",
  "ne.jp",
  "com.tr",
  "com.ua",
  "com.pa",
  "com.do",
  "com.bd",
]);
function domainRootLabel(domain: string): string {
  const parts = domain.split(".");
  if (parts.length <= 1) return domain;
  const lastTwo = parts.slice(-2).join(".");
  const suffixParts = MULTI_PART_TLDS.has(lastTwo) && parts.length >= 3 ? 2 : 1;
  return parts[parts.length - 1 - suffixParts] ?? parts[0];
}
export function cleanSuggestedDomain(
  value: unknown,
  query: string,
): string | null {
  if (typeof value !== "string") return null;
  const domain = value.trim().toLowerCase().replace(/^www\./, "");
  if (
    domain.length < 4 || domain.length > 100 || !DOMAIN_REGEX.test(domain) ||
    /^[0-9]+$/.test(domain.split(".").at(-1)!)
  ) return null;
  const sld = domainRootLabel(domain).replace(/[^a-z0-9]/g, "");
  const norm = query.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();
  const compact = norm.replace(/[^a-z0-9]/g, "");
  if (compact.length >= 2 && (sld === compact || sld.includes(compact))) {
    return domain;
  }
  const tokens = norm.split(/[^a-z0-9]+/).filter((t) => t.length >= 3);
  if (tokens.some((t) => sld.includes(t))) return domain;
  return null;
}
export function parseCandidates(payload: unknown): Candidate[] {
  const data = (payload as { data?: unknown })?.data;
  if (!Array.isArray(data)) throw new Error("PROVIDER_UNAVAILABLE");
  const domains = new Set<string>();
  return data.flatMap((v): Candidate[] => {
    if (typeof v?.name !== "string" || typeof v?.domain !== "string") return [];
    const domain = v.domain.toLowerCase();
    const name = v.name.trim();
    if (
      !name || /\p{Cc}/u.test(name) || name.length > 60 ||
      domain.length > 253 || domains.has(domain) ||
      !/^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$/.test(
        domain,
      ) ||
      /^[0-9]+$/.test(domain.split(".").at(-1)!) ||
      domain.split(".").some((s: string) => s.length > 63) ||
      /\d{12,}|(?:cvv|cvc)\s*\d/i.test(name)
    ) return [];
    let logo_url: string | null = null;
    try {
      const url = new URL(v.logo_url);
      if (
        url.protocol === "https:" && url.hostname === "img.logo.dev" &&
        !url.username && !url.password && !url.port
      ) {
        url.searchParams.set("fallback", "404");
        logo_url = url.href;
      }
    } catch { /* preview optional */ }
    domains.add(domain);
    return [{ name, domain, logo_url }];
  }).slice(0, 5);
}
export type Dependencies = {
  authenticate(token: string): Promise<string | null>;
  rpc(
    name: string,
    body: Record<string, unknown>,
    token?: string,
  ): Promise<unknown>;
  merchant?(
    id: string,
    token: string,
  ): Promise<Record<string, unknown> | undefined>;
  catalog(query: string, token: string): Promise<Record<string, unknown>[]>;
  fetchImpl: typeof fetch;
  secret: string;
  sync(id: string): Promise<void>;
};
const headers = {
  "content-type": "application/json",
  "cache-control": "private, no-store",
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization, apikey, content-type",
};
const json = (v: unknown, status = 200) =>
  new Response(JSON.stringify(v), { status, headers });
export function createMerchantSearchHandler(d: Dependencies) {
  return async (req: Request): Promise<Response> => {
    if (req.method === "OPTIONS") return new Response(null, { headers });
    if (req.method !== "POST") return json({ code: "METHOD_NOT_ALLOWED" }, 405);
    const token = req.headers.get("authorization")?.match(/^Bearer (.+)$/i)
      ?.[1];
    if (!token) return json({ code: "UNAUTHENTICATED" }, 401);
    try {
      const user = await d.authenticate(token);
      if (!user) return json({ code: "UNAUTHENTICATED" }, 401);
      const b = await req.json().catch(() => null);
      if (!b || typeof b !== "object") {
        return json({ code: "INVALID_REQUEST" }, 400);
      }
      if (b.action === "private") {
        if (typeof b.name !== "string") {
          return json({ code: "INVALID_REQUEST" }, 400);
        }
        return json({
          merchant: await d.rpc("create_private_merchant_v1", {
            p_name: b.name,
          }, token),
        });
      }
      if (typeof b.query !== "string") {
        return json({ code: "INVALID_QUERY" }, 400);
      }
      const query = normalizeQuery(b.query);
      if (
        query.length < 2 || query.length > 60 || /\p{Cc}/u.test(query)
      ) return json({ code: "INVALID_QUERY" }, 400);
      if (b.action === "add") {
        if (typeof b.domain !== "string") {
          return json({ code: "INVALID_REQUEST" }, 400);
        }
        const merchant = await d.rpc("add_merchant_from_logo_dev_v1", {
          p_query: query,
          p_domain: b.domain,
        }, token) as Record<string, unknown>;
        if (merchant.needs_logo_sync === true) {
          await d.sync(merchant.id as string).catch(() => undefined);
        }
        const refreshed = merchant.needs_logo_sync === true
          ? await (d.merchant
            ? d.merchant(merchant.id as string, token).catch(() => undefined)
            : d.catalog("", token).then((rows) =>
              rows.find((m) => m.id === merchant.id)
            ).catch(() => undefined))
          : undefined;
        return json({ merchant: refreshed ?? merchant });
      }
      if (b.action !== undefined && b.action !== "search") {
        return json({ code: "INVALID_REQUEST" }, 400);
      }
      if (b.internet !== true) {
        const catalog = await d.catalog(query, token);
        return json({ catalog, candidates: [] });
      }
      const suggestedDomain = cleanSuggestedDomain(b.suggestedDomain, query);
      // Fetch visible catalog in parallel with cache/provider lookup to eliminate sequential DB round-trips.
      const visiblePromise = d.catalog(query, token);
      let candidates = await d.rpc("merchant_search_cache_v1", {
        p_user: user,
        p_query: query,
      }) as Candidate[] | null;
      let cacheDirty = false;
      const searchProvider = async (
        searchTerm: string,
        limit: number,
      ): Promise<
        | { ok: true; items: Candidate[] }
        | { ok: false; status: number; code: string }
      > => {
        const url = new URL("https://api.logo.dev/v2/search");
        url.search = new URLSearchParams({
          q: searchTerm,
          method: "match",
          limit: String(limit),
        }).toString();
        const response = await d.fetchImpl(url, {
          headers: { authorization: `Bearer ${d.secret}` },
          signal: AbortSignal.timeout(15000),
          redirect: "error",
        });
        if (!response.ok) {
          await response.body?.cancel();
          return {
            ok: false,
            status: response.status === 429 ? 429 : 503,
            code: response.status === 429
              ? "PROVIDER_RATE_LIMITED"
              : "PROVIDER_UNAVAILABLE",
          };
        }
        return { ok: true, items: parseCandidates(await response.json()) };
      };
      if (candidates === null) {
        let fetched: Awaited<ReturnType<typeof searchProvider>>;
        try {
          fetched = await searchProvider(query, 5);
        } catch (error) {
          await d.rpc("merchant_search_cache_v1", {
            p_user: user,
            p_query: query,
            p_clear_inflight: true,
          }).catch(() => undefined);
          await visiblePromise.catch(() => undefined);
          throw error;
        }
        if (!fetched.ok) {
          await d.rpc("merchant_search_cache_v1", {
            p_user: user,
            p_query: query,
            p_clear_inflight: true,
          }).catch(() => undefined);
          await visiblePromise.catch(() => undefined);
          return json({ code: fetched.code }, fetched.status);
        }
        candidates = fetched.items;
        cacheDirty = true;
      }
      if (
        suggestedDomain &&
        !candidates.some((c) => c.domain === suggestedDomain)
      ) {
        // Verify AI-suggested domain against Logo.dev; never trust or surface an unverified domain.
        const verified = await searchProvider(suggestedDomain, 3)
          .catch(() => null);
        const match = verified?.ok
          ? verified.items.find((c) =>
            c.domain === suggestedDomain && c.logo_url !== null
          )
          : undefined;
        if (match) {
          candidates = [
            match,
            ...candidates.filter((c) => c.domain !== match.domain),
          ].slice(0, 5);
          cacheDirty = true;
        }
      }
      if (cacheDirty) {
        await d.rpc("merchant_search_cache_v1", {
          p_user: user,
          p_query: query,
          p_candidates: candidates,
        });
      }
      const visible = await visiblePromise;
      const cleanQuery = query.replace(/[%*_]/g, "");
      const catalog = visible.filter((m) =>
        typeof m.normalized_name === "string" &&
        m.normalized_name.toLowerCase().includes(cleanQuery)
      );
      return json({
        catalog,
        candidates: candidates.map((c) => {
          const m = visible.find((m) => m.domain === c.domain);
          const logo = c.logo_url ? new URL(c.logo_url) : null;
          logo?.searchParams.set("fallback", "404");
          return {
            ...c,
            logo_url: logo?.href ?? null,
            query,
            alreadyInCatalog: !!m,
            merchantId: m?.id,
          };
        }),
      });
    } catch (e) {
      const code = e instanceof Error ? e.message : "";
      if (code.includes("SHARED_MERCHANT_ADDS_DISABLED")) {
        return json({ code: "SHARED_MERCHANT_ADDS_DISABLED" }, 409);
      }
      if (code.includes("MERCHANT_RATE_LIMITED")) {
        return json({ code: "MERCHANT_RATE_LIMITED" }, 429);
      }
      if (
        ["CANDIDATE_NOT_CACHED", "DOMAIN_EXCLUDED", "INVALID_MERCHANT_NAME"]
          .some((v) => code.includes(v))
      ) {
        return json({
          code: code.includes("CANDIDATE_NOT_CACHED")
            ? "CANDIDATE_NOT_CACHED"
            : code.includes("DOMAIN_EXCLUDED")
            ? "DOMAIN_EXCLUDED"
            : "INVALID_MERCHANT_NAME",
        }, 400);
      }
      return json({ code: "SERVICE_UNAVAILABLE" }, 503);
    }
  };
}
export function createDefaultAuthenticate(
  url: string,
  key: string,
  fetchImpl: typeof fetch = fetch,
): Dependencies["authenticate"] {
  return async (token) => {
    const r = await fetchImpl(`${url}/auth/v1/user`, {
      headers: { apikey: key, authorization: `Bearer ${token}` },
      signal: AbortSignal.timeout(10000),
    });
    if (!r.ok) {
      await r.body?.cancel();
      if (r.status >= 500 || r.status === 429) {
        throw new Error("SERVICE_UNAVAILABLE");
      }
      return null;
    }
    const payload = await r.json();
    if (
      payload?.is_anonymous === true ||
      payload?.app_metadata?.provider === "anonymous"
    ) {
      return null;
    }
    return typeof payload?.id === "string" ? payload.id : null;
  };
}

if (import.meta.main) {
  const url = Deno.env.get("SUPABASE_URL")!;
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const secret = Deno.env.get("LOGO_DEV_SECRET_KEY")!;
  const rest = async (path: string, init: RequestInit = {}, token = key) => {
    const r = await fetch(`${url}/rest/v1/${path}`, {
      ...init,
      headers: {
        apikey: key,
        authorization: `Bearer ${token}`,
        "content-type": "application/json",
      },
      signal: AbortSignal.timeout(20000),
    });
    if (!r.ok) {
      const p = await r.json().catch(() => ({}));
      throw new Error(p.message ?? "SERVICE_UNAVAILABLE");
    }
    return r.json();
  };
  const sync = createMerchantLogoSyncHandler({
    store: createLogoStore(url, key),
    fetchImpl: fetch,
    now: () => new Date(),
    sleep: (ms) => new Promise((r) => setTimeout(r, ms)),
    random: Math.random,
  }, { serviceRoleKey: key, logoDevSecretKey: secret, concurrency: 1 });
  Deno.serve(
    createMerchantSearchHandler({
      secret,
      fetchImpl: fetch,
      authenticate: createDefaultAuthenticate(url, key),
      rpc: (name, body, token) =>
        rest(
          `rpc/${name}`,
          { method: "POST", body: JSON.stringify(body) },
          token,
        ),
      merchant: async (id, token) => {
        const params = new URLSearchParams({
          select: "*",
          id: `eq.${id}`,
          limit: "1",
        });
        return (await rest(`merchant_services?${params}`, {}, token))[0];
      },
      catalog: (query, token) => {
        const params = new URLSearchParams({
          select:
            "id,name,normalized_name,is_active,version,default_category_id,priority,logo_key,brand_color,logo_path,logo_dark_path,logo_source,domain,user_id,logo_status,catalog_origin",
          is_active: "eq.true",
          deleted_at: "is.null",
        });
        if (query) {
          const clean = query.replace(/[%*_(),]/g, "");
          if (clean) {
            params.set(
              "or",
              `(normalized_name.ilike.*${clean}*,domain.ilike.*${clean}*)`,
            );
          }
        }
        return rest(`merchant_services?${params}`, {}, token);
      },
      sync: async (id) => {
        const r = await sync(
          new Request("http://localhost/merchant-logo-sync", {
            method: "POST",
            headers: {
              authorization: `Bearer ${key}`,
              "content-type": "application/json",
            },
            body: JSON.stringify({ merchantIds: [id] }),
          }),
        );
        await r.body?.cancel();
      },
    }),
  );
}
