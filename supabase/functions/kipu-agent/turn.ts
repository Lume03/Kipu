import { record } from "../_shared/movement-ai.ts";
import { type Call, type Input, type ToolResult } from "./contract.ts";

export type Round = {
  parts: Record<string, unknown>[];
  callIds: (string | null)[];
  results: ToolResult[];
};

export type Turn = {
  user: string;
  hash: string;
  expires: number;
  round: number;
  history: Round[];
  pending: Round;
  phoneCalls: Call[];
};

const encoder = new TextEncoder();
const decoder = new TextDecoder();
function encode(bytes: Uint8Array) {
  let raw = "";
  for (let offset = 0; offset < bytes.length; offset += 8192) {
    raw += String.fromCharCode(...bytes.subarray(offset, offset + 8192));
  }
  return btoa(raw).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}
const decode = (encoded: string) =>
  Uint8Array.from(
    atob(encoded.replaceAll("-", "+").replaceAll("_", "/")),
    (char) => char.charCodeAt(0),
  );
const maxTokenChars = 400 * 1024;
export const maxRounds = 3;

export async function sha256(value: string) {
  return encode(
    new Uint8Array(
      await crypto.subtle.digest(
        "SHA-256",
        encoder.encode(value),
      ),
    ),
  );
}

export const requestHash = (input: Input) => sha256(JSON.stringify(input));

export function createTurnSigner(secret: string) {
  const bytes = encoder.encode(secret);
  if (bytes.length < 32) return null;
  const key = crypto.subtle.importKey(
    "raw",
    bytes,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign", "verify"],
  );
  return {
    async sign(turn: Turn) {
      const body = encode(encoder.encode(JSON.stringify(turn)));
      const signature = await crypto.subtle.sign(
        "HMAC",
        await key,
        encoder.encode(body),
      );
      const token = body + "." + encode(new Uint8Array(signature));
      return token.length <= maxTokenChars ? token : null;
    },

    async verify(
      token: string,
      user: string,
      hash: string,
      now: number,
    ): Promise<Turn | null> {
      if (token.length > maxTokenChars || !/^[\w-]+\.[\w-]{43}$/.test(token)) {
        return null;
      }
      const [body, signature] = token.split(".");
      try {
        const decoded = decode(signature);
        if (
          encode(decoded) !== signature ||
          !await crypto.subtle.verify(
            "HMAC",
            await key,
            decoded,
            encoder.encode(body),
          )
        ) return null;
        const turn: unknown = JSON.parse(decoder.decode(decode(body)));
        if (
          !record(turn) || turn.user !== user || turn.hash !== hash ||
          typeof turn.expires !== "number" ||
          now >= turn.expires || typeof turn.round !== "number" ||
          !Number.isInteger(turn.round) ||
          turn.round < 1 || turn.round > maxRounds
        ) return null;
        return turn as Turn;
      } catch {
        return null;
      }
    },
  };
}
