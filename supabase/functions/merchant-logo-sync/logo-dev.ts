// Server-side Logo.dev client. The secret key never leaves the Edge Function runtime.
export const LOGO_DEV_API = "https://api.logo.dev/v2/brands/logo";
export const MAX_LOGO_BYTES = 512 * 1024;

export type LogoLookup =
  | { kind: "ok"; url: string; etag: string }
  | { kind: "not_found" }
  | { kind: "not_indexed"; retryAfterSeconds: number | null }
  | { kind: "error"; code: string };

export type LogoDevDependencies = {
  fetchImpl: typeof fetch;
  sleep: (milliseconds: number) => Promise<void>;
  random: () => number;
};

const MAX_ATTEMPTS = 3;
const MAX_WAIT_MS = 15_000;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function headerSeconds(response: Response, ...names: string[]): number | null {
  for (const name of names) {
    const raw = response.headers.get(name);
    const parsed = raw === null ? NaN : Number(raw);
    if (Number.isFinite(parsed) && parsed >= 0) return parsed;
  }
  return null;
}

// v2 wraps the image in `{data: {...}}`; older shapes (`{logo: {...}}` or bare) are still accepted.
function unwrap(payload: unknown): Record<string, unknown> | null {
  if (!isRecord(payload)) return null;
  if (isRecord(payload.data)) return payload.data;
  if (isRecord(payload.logo)) return payload.logo;
  return payload;
}

export const ALLOWED_LOGO_CDN_HOSTS = new Set(["img.logo.dev"]);

export async function lookupSearchImage(
  domain: string,
  name: string,
  secret: string,
  fetchImpl: typeof fetch,
): Promise<string | null> {
  const query = new URLSearchParams({ q: name, method: "match", limit: "5" });
  try {
    const response = await fetchImpl(
      `https://api.logo.dev/v2/search?${query}`,
      {
        headers: { authorization: `Bearer ${secret}` },
        redirect: "error",
        signal: AbortSignal.timeout(8_000),
      },
    );
    if (!response.ok) {
      await response.body?.cancel();
      return null;
    }
    const payload = await response.json();
    if (!Array.isArray(payload?.data)) return null;
    const candidate = payload.data.find((row: { domain?: unknown }) =>
      typeof row?.domain === "string" && row.domain.toLowerCase() === domain
    );
    const image = new URL(candidate?.logo_url);
    if (
      image.origin !== "https://img.logo.dev" || image.username ||
      image.password || image.pathname !== `/${domain}`
    ) return null;
    image.searchParams.set("fallback", "404");
    return image.toString();
  } catch {
    return null;
  }
}

export function parseLogoPayload(
  payload: unknown,
): { url: string; etag: string } | null {
  const candidate = unwrap(payload);
  if (!candidate) return null;
  const url = candidate.url;
  const etag = candidate.etag;
  if (typeof url !== "string") return null;
  let parsedUrl: URL;
  try {
    parsedUrl = new URL(url);
  } catch {
    return null;
  }
  if (parsedUrl.protocol !== "https:") return null;
  if (!ALLOWED_LOGO_CDN_HOSTS.has(parsedUrl.hostname.toLowerCase())) {
    return null;
  }
  if (typeof etag !== "string" || etag.length === 0) return null;
  return { url, etag };
}

export async function lookupLogo(
  domain: string,
  secretKey: string,
  deps: LogoDevDependencies,
): Promise<LogoLookup> {
  for (let attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
    let response: Response;
    try {
      response = await deps.fetchImpl(
        `${LOGO_DEV_API}?domain=${encodeURIComponent(domain)}`,
        {
          headers: {
            authorization: `Bearer ${secretKey}`,
            accept: "application/json",
          },
          signal: AbortSignal.timeout(20_000),
        },
      );
    } catch {
      return { kind: "error", code: "LOGO_DEV_UNREACHABLE" };
    }

    if (response.status === 429) {
      await response.body?.cancel();
      if (attempt === MAX_ATTEMPTS) {
        return { kind: "error", code: "LOGO_DEV_RATE_LIMITED" };
      }
      const seconds =
        headerSeconds(response, "retry-after", "ratelimit-reset") ??
          2 ** attempt;
      const wait = Math.min(seconds * 1_000, MAX_WAIT_MS) +
        Math.floor(deps.random() * 500);
      await deps.sleep(wait);
      continue;
    }
    if (response.status === 404) {
      await response.body?.cancel();
      return { kind: "not_found" };
    }
    if (response.status === 202) {
      await response.body?.cancel();
      return {
        kind: "not_indexed",
        retryAfterSeconds: headerSeconds(response, "retry-after"),
      };
    }
    if (!response.ok) {
      await response.body?.cancel();
      return { kind: "error", code: `LOGO_DEV_HTTP_${response.status}` };
    }
    const payload: unknown = await response.json().catch(() => null);
    const status = unwrap(payload)?.status;
    if (status === "not_indexed") {
      return {
        kind: "not_indexed",
        retryAfterSeconds: headerSeconds(response, "retry-after"),
      };
    }
    if (status === "not_found") {
      return { kind: "not_found" };
    }
    const logo = parseLogoPayload(payload);
    return logo
      ? { kind: "ok", ...logo }
      : { kind: "error", code: "LOGO_DEV_INVALID_RESPONSE" };
  }
  return { kind: "error", code: "LOGO_DEV_RATE_LIMITED" };
}

// The signed download URL carries its own authorization: never attach the API key to it.
export function variantUrl(signedUrl: string, theme: "light" | "dark"): string {
  const url = new URL(signedUrl);
  url.searchParams.set("size", "256");
  url.searchParams.set("format", "webp");
  url.searchParams.set("theme", theme);
  return url.toString();
}

export type ImageDownload =
  | { ok: true; bytes: Uint8Array; contentType: string }
  | { ok: false; code: string };

export async function downloadVariant(
  signedUrl: string,
  theme: "light" | "dark",
  fetchImpl: typeof fetch,
): Promise<ImageDownload> {
  let currentUrl: URL;
  try {
    currentUrl = new URL(variantUrl(signedUrl, theme));
  } catch {
    return { ok: false, code: "LOGO_DOWNLOAD_INVALID_URL" };
  }
  if (
    currentUrl.protocol !== "https:" ||
    !ALLOWED_LOGO_CDN_HOSTS.has(currentUrl.hostname.toLowerCase())
  ) {
    return { ok: false, code: "LOGO_DOWNLOAD_FORBIDDEN_HOST" };
  }

  const MAX_REDIRECTS = 3;
  let response: Response | undefined;

  for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
    try {
      response = await fetchImpl(currentUrl.toString(), {
        signal: AbortSignal.timeout(20_000),
        redirect: "manual",
      });
    } catch {
      return { ok: false, code: "LOGO_DOWNLOAD_UNREACHABLE" };
    }

    if ([301, 302, 303, 307, 308].includes(response.status)) {
      if (hop === MAX_REDIRECTS) {
        await response.body?.cancel();
        return { ok: false, code: "LOGO_DOWNLOAD_TOO_MANY_REDIRECTS" };
      }
      const location = response.headers.get("location");
      await response.body?.cancel();
      if (!location) {
        return { ok: false, code: "LOGO_DOWNLOAD_INVALID_REDIRECT" };
      }
      let nextUrl: URL;
      try {
        nextUrl = new URL(location, currentUrl);
      } catch {
        return { ok: false, code: "LOGO_DOWNLOAD_INVALID_REDIRECT" };
      }
      if (
        nextUrl.protocol !== "https:" ||
        !ALLOWED_LOGO_CDN_HOSTS.has(nextUrl.hostname.toLowerCase())
      ) {
        return { ok: false, code: "LOGO_DOWNLOAD_FORBIDDEN_HOST" };
      }
      currentUrl = nextUrl;
      continue;
    }

    if (response.url) {
      try {
        const finalUrl = new URL(response.url);
        if (
          finalUrl.protocol !== "https:" ||
          !ALLOWED_LOGO_CDN_HOSTS.has(finalUrl.hostname.toLowerCase())
        ) {
          await response.body?.cancel();
          return { ok: false, code: "LOGO_DOWNLOAD_FORBIDDEN_HOST" };
        }
      } catch {
        await response.body?.cancel();
        return { ok: false, code: "LOGO_DOWNLOAD_INVALID_URL" };
      }
    }

    break;
  }

  if (!response) {
    return { ok: false, code: "LOGO_DOWNLOAD_UNREACHABLE" };
  }

  if (!response.ok) {
    await response.body?.cancel();
    return { ok: false, code: `LOGO_DOWNLOAD_HTTP_${response.status}` };
  }
  const contentType =
    response.headers.get("content-type")?.split(";")[0].trim().toLowerCase() ??
      "";
  if (!contentType.startsWith("image/")) {
    await response.body?.cancel();
    return { ok: false, code: "LOGO_DOWNLOAD_NOT_IMAGE" };
  }
  const declared = Number(response.headers.get("content-length") ?? 0);
  if (declared > MAX_LOGO_BYTES) {
    await response.body?.cancel();
    return { ok: false, code: "LOGO_DOWNLOAD_TOO_LARGE" };
  }

  if (!response.body) {
    return { ok: false, code: "LOGO_DOWNLOAD_EMPTY" };
  }

  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let totalBytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) {
        totalBytes += value.byteLength;
        if (totalBytes > MAX_LOGO_BYTES) {
          await reader.cancel().catch(() => {});
          return { ok: false, code: "LOGO_DOWNLOAD_TOO_LARGE" };
        }
        chunks.push(value);
      }
    }
  } catch {
    return { ok: false, code: "LOGO_DOWNLOAD_UNREACHABLE" };
  }

  if (totalBytes === 0) return { ok: false, code: "LOGO_DOWNLOAD_EMPTY" };

  const bytes = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }

  return { ok: true, bytes, contentType };
}
