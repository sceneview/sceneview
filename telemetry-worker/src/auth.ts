import type { MiddlewareHandler } from "hono";
import type { Env } from "./env.js";

const encoder = new TextEncoder();

/**
 * Constant-time string comparison. Both inputs are hashed to fixed-length
 * SHA-256 digests first, so neither the content nor the length of the
 * expected value leaks through response timing.
 */
async function timingSafeEqualStrings(a: string, b: string): Promise<boolean> {
  const [da, db] = await Promise.all([
    crypto.subtle.digest("SHA-256", encoder.encode(a)),
    crypto.subtle.digest("SHA-256", encoder.encode(b)),
  ]);
  const va = new Uint8Array(da);
  const vb = new Uint8Array(db);
  let diff = 0;
  for (let i = 0; i < va.length; i++) diff |= va[i] ^ vb[i];
  return diff === 0;
}

// Logged once per isolate, not per request: an unauthenticated caller must not
// be able to flood the worker's logs by hitting a read route.
let missingTokenLogged = false;

/**
 * Lets a request through only with `Authorization: Bearer <STATS_TOKEN>`. While
 * the secret is not configured every request gets the same 401 as a wrong token:
 * a missing secret never means open access, and only the worker's logs tell it.
 */
export const requireStatsToken: MiddlewareHandler<{ Bindings: Env }> = async (c, next) => {
  const token = c.env.STATS_TOKEN;
  if (!token && !missingTokenLogged) {
    missingTokenLogged = true;
    console.error(
      "STATS_TOKEN is not configured: every read route answers 401 until it is set (wrangler secret put STATS_TOKEN).",
    );
  }
  // The scheme name is case-insensitive and one or more spaces follow it (RFC 7235 §2.1).
  const credentials = /^bearer +(.*)$/i.exec(c.req.header("Authorization") ?? "")?.[1] ?? "";
  // The comparison always runs, so a request takes the same path whether the
  // secret is set or not; only its result is ignored when it is missing.
  const matches = await timingSafeEqualStrings(credentials, token ?? "");
  if (!token || !matches) {
    return c.json({ error: "unauthorized" }, 401, { "WWW-Authenticate": "Bearer" });
  }
  await next();
};
