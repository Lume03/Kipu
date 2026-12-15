import {
  cleanSuggestedDomain,
  createDefaultAuthenticate,
  createMerchantSearchHandler,
  type Dependencies,
  normalizeQuery,
  parseCandidates,
} from "./index.ts";
const assert = (v: unknown) => {
  if (!v) throw new Error("assertion failed");
};
function fixture(overrides: Partial<Dependencies> = {}) {
  let fetches = 0;
  let syncs = 0;
  const calls: string[] = [];
  const d: Dependencies = {
    secret: "secret",
    authenticate: () => Promise.resolve("u"),
    catalog: () => Promise.resolve([]),
    rpc: (n) => {
      calls.push(n);
      return Promise.resolve(null);
    },
    fetchImpl: () => {
      fetches++;
      return Promise.resolve(
        new Response(
          JSON.stringify({
            data: [{
              name: "Brand",
              domain: "brand.test",
              logo_url: "https://img.logo.dev/brand.test",
            }],
          }),
        ),
      );
    },
    sync: () => {
      syncs++;
      return Promise.resolve();
    },
    ...overrides,
  };
  const handler = createMerchantSearchHandler(d);
  const request = (b: unknown, auth = true) =>
    handler(
      new Request("http://test", {
        method: "POST",
        headers: auth ? { authorization: "Bearer token" } : {},
        body: JSON.stringify(b),
      }),
    );
  return {
    request,
    calls,
    get fetches() {
      return fetches;
    },
    get syncs() {
      return syncs;
    },
  };
}
Deno.test("missing auth rejected", async () => {
  const f = fixture();
  assert(
    (await f.request({ query: "brand", internet: true }, false)).status === 401,
  );
  assert(f.fetches === 0);
});
Deno.test("invalid JWT rejected", async () => {
  const f = fixture({ authenticate: () => Promise.resolve(null) });
  assert((await f.request({ query: "brand", internet: true })).status === 401);
});
Deno.test("local search does not call provider or quota", async () => {
  const f = fixture();
  assert((await f.request({ query: "brand" })).status === 200);
  assert(f.fetches === 0 && f.calls.length === 0);
});
Deno.test("explicit search normalizes and caches", async () => {
  const f = fixture();
  const p = await (await f.request({ query: "  BRAND  ", internet: true }))
    .json();
  assert(p.candidates[0].query === "brand");
  assert(f.fetches === 1 && f.calls.length === 2);
});
Deno.test("cache hit and domain membership", async () => {
  const f = fixture({
    rpc: () =>
      Promise.resolve([{
        name: "Brand",
        domain: "brand.test",
        logo_url: null,
      }]),
    catalog: () => Promise.resolve([{ id: "id", domain: "brand.test" }]),
  });
  const p = await (await f.request({ query: "brand", internet: true })).json();
  assert(f.fetches === 0 && p.candidates[0].merchantId === "id");
});
Deno.test("invalid query rejected before quota", async () => {
  const f = fixture();
  assert((await f.request({ query: "x", internet: true })).status === 400);
  assert(!f.calls.length);
});
for (
  const [label, error, status] of [
    ["quota", "MERCHANT_RATE_LIMITED detail", 429],
    ["uncached", "CANDIDATE_NOT_CACHED detail", 400],
    ["excluded", "DOMAIN_EXCLUDED detail", 400],
  ] as const
) {
  Deno.test(label + " sanitized", async () => {
    const f = fixture({
      rpc: () => Promise.reject(new Error(error)),
    });
    const r = await f.request({
      action: "add",
      query: "brand",
      domain: "brand.test",
    });
    assert(r.status === status);
    assert(!(await r.text()).includes("detail"));
  });
}
Deno.test("provider 429 sanitized", async () => {
  const f = fixture({
    fetchImpl: () => Promise.resolve(new Response("secret", { status: 429 })),
  });
  const r = await f.request({ query: "brand", internet: true });
  assert(r.status === 429);
  assert(!(await r.text()).includes("secret"));
});
Deno.test("network failure sanitized", async () => {
  const f = fixture({
    fetchImpl: () => Promise.reject(new Error("secret")),
  });
  const r = await f.request({ query: "brand", internet: true });
  assert(r.status === 503);
  assert(!(await r.text()).includes("secret"));
});
Deno.test("only newly inserted merchant triggers download", async () => {
  let created = true;
  const f = fixture({
    rpc: () => Promise.resolve({ id: "id", needs_logo_sync: created }),
  });
  await f.request({ action: "add", query: "brand", domain: "brand.test" });
  created = false;
  await f.request({ action: "add", query: "brand", domain: "brand.test" });
  assert(f.syncs === 1);
});
Deno.test("private never calls provider", async () => {
  const f = fixture({ rpc: () => Promise.resolve({ id: "id" }) });
  assert(
    (await f.request({ action: "private", name: "My shop" })).status === 200,
  );
  assert(f.fetches === 0);
});
Deno.test("domain and preview validation", () => {
  const rows = parseCandidates({
    data: [{ name: "Bad", domain: "https://evil.test" }, {
      name: "Good",
      domain: "good.test",
      logo_url: "https://evil.test/a",
    }, { name: "Dup", domain: "good.test" }],
  });
  assert(rows.length === 1 && rows[0].logo_url === null);
  assert(normalizeQuery("\uFF21  B") === "a b");
});

Deno.test("pending existing merchant retry returns fresh published logo by ID", async () => {
  let synced = false;
  const f = fixture({
    rpc: () =>
      Promise.resolve({
        id: "miniso",
        domain: "miniso.test",
        needs_logo_sync: true,
      }),
    sync: () => {
      synced = true;
      return Promise.resolve();
    },
    merchant: (id) => {
      if (!synced || id !== "miniso") {
        return Promise.reject(new Error("Unexpected merchant lookup"));
      }
      return Promise.resolve({
        id,
        domain: "miniso.test",
        logo_path: "logo-dev/miniso.test/v1.webp",
        logo_status: "READY",
      });
    },
    catalog: () =>
      Promise.reject(new Error("must not scan a paginated catalog")),
  });
  const r = await f.request({
    action: "add",
    query: "miniso",
    domain: "miniso.test",
  });
  const body = await r.json();
  assert(
    r.status === 200 &&
      body.merchant.logo_path === "logo-dev/miniso.test/v1.webp",
  );
});
Deno.test("logo failure retains merchant ID and domain without inventing a logo", async () => {
  const f = fixture({
    rpc: () =>
      Promise.resolve({
        id: "miniso",
        domain: "miniso.test",
        needs_logo_sync: true,
      }),
    sync: () => Promise.reject(new Error("provider unavailable")),
    merchant: () => Promise.resolve(undefined),
  });
  const body = await (await f.request({
    action: "add",
    query: "miniso",
    domain: "miniso.test",
  })).json();
  assert(
    body.merchant.id === "miniso" && body.merchant.domain === "miniso.test" &&
      !body.merchant.logo_path,
  );
});
Deno.test("operator switch error is actionable and does not call provider", async () => {
  const f = fixture({
    rpc: () => Promise.reject(new Error("SHARED_MERCHANT_ADDS_DISABLED")),
  });
  const r = await f.request({
    action: "add",
    query: "miniso",
    domain: "miniso.test",
  });
  assert(
    r.status === 409 &&
      (await r.json()).code === "SHARED_MERCHANT_ADDS_DISABLED",
  );
  assert(f.fetches === 0 && f.syncs === 0);
});

Deno.test("suggested domain is verified via Logo.dev and merged when missing from query results", async () => {
  const seenUrls: string[] = [];
  const f = fixture({
    fetchImpl: ((input: string | URL | Request) => {
      const url = String(input);
      seenUrls.push(url);
      if (url.includes("q=maestro.com.pe")) {
        return Promise.resolve(
          new Response(
            JSON.stringify({
              data: [{
                name: "Maestro Perú",
                domain: "maestro.com.pe",
                logo_url: "https://img.logo.dev/maestro.com.pe",
              }],
            }),
          ),
        );
      }
      return Promise.resolve(
        new Response(
          JSON.stringify({
            data: [{
              name: "Maestro",
              domain: "go-maestro.com",
              logo_url: "https://img.logo.dev/go-maestro.com",
            }],
          }),
        ),
      );
    }) as typeof fetch,
  });
  const p = await (await f.request({
    query: "Maestro",
    internet: true,
    suggestedDomain: "maestro.com.pe",
  })).json();
  assert(seenUrls.length === 2);
  assert(p.candidates[0].domain === "maestro.com.pe");
  assert(p.candidates[1].domain === "go-maestro.com");
});

Deno.test("unverified or unrelated suggested domain is never fabricated", async () => {
  assert(cleanSuggestedDomain("evil.com", "maestro") === null);
  assert(cleanSuggestedDomain("https://maestro.com.pe/x", "maestro") === null);
  assert(
    cleanSuggestedDomain("www.maestro.com.pe", "maestro") === "maestro.com.pe",
  );
  const f = fixture({
    fetchImpl: ((input: string | URL | Request) => {
      const url = String(input);
      if (url.includes("q=maestro.com.pe")) {
        return Promise.resolve(new Response(JSON.stringify({ data: [] })));
      }
      return Promise.resolve(
        new Response(
          JSON.stringify({
            data: [{
              name: "Maestro",
              domain: "go-maestro.com",
              logo_url: "https://img.logo.dev/go-maestro.com",
            }],
          }),
        ),
      );
    }) as typeof fetch,
  });
  const p = await (await f.request({
    query: "Maestro",
    internet: true,
    suggestedDomain: "maestro.com.pe",
  })).json();
  assert(
    p.candidates.length === 1 && p.candidates[0].domain === "go-maestro.com",
  );
});

Deno.test("provider failure clears inflight row and internet search filters catalog by query", async () => {
  const rpcBodies: Record<string, unknown>[] = [];
  const catalogQueries: string[] = [];
  const f = fixture({
    rpc: (_name, body) => {
      rpcBodies.push(body);
      return Promise.resolve(null);
    },
    catalog: (query) => {
      catalogQueries.push(query);
      return Promise.resolve([]);
    },
    fetchImpl: () => Promise.resolve(new Response("down", { status: 503 })),
  });
  const res = await f.request({ query: "brand", internet: true });
  assert(res.status === 503);
  assert(catalogQueries.length === 1 && catalogQueries[0] === "brand");
  assert(rpcBodies.some((body) => body.p_clear_inflight === true && body.p_query === "brand"));
});

Deno.test("createDefaultAuthenticate returns 503 on Auth 5xx and rejects anonymous users", async () => {
  const auth503 = createDefaultAuthenticate("https://example.test", "key", () =>
    Promise.resolve(new Response("err", { status: 503 }))
  );
  let threw = false;
  try {
    await auth503("tok");
  } catch {
    threw = true;
  }
  assert(threw);

  const authAnon = createDefaultAuthenticate("https://example.test", "key", () =>
    Promise.resolve(Response.json({ id: "u1", is_anonymous: true }))
  );
  assert((await authAnon("tok")) === null);
});
