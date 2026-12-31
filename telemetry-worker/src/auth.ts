import type { MiddlewareHandler } from "hono";
import type { Env } from "./env.js";

// ── Read-route auth — fail closed ────────────────────────────────────────────
// Every read route requires `Authorization: Bearer <STATS_TOKEN>`. When the
// STATS_TOKEN secret is not configured, every request is refused: a missing
// secret must never mean open access. The refusal is the same 401 a wrong
// token gets, so a caller cannot tell whether the secret is set; the missing
// secret is only reported in the worker's own logs.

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

/**
 * Credentials of a `Bearer` Authorization header, or null for any other
 * header. The scheme name is case-insensitive (RFC 7235 §2.1), so `bearer`
 * and `BEARER` are accepted; it is followed by one or more spaces.
 */
function bearerCredentials(header: string | undefined): string | null {
  const match = /^bearer +(.*)$/i.exec(header ?? "");
  return match ? match[1] : null;
}

// Logged once per isolate, not per request: an unauthenticated caller must not
// be able to flood the worker's logs by hitting a read route.
let missingTokenLogged = false;

export const requireStatsToken: MiddlewareHandler<{ Bindings: Env }> = async (c, next) => {
  const token = c.env.STATS_TOKEN;
  if (!token && !missingTokenLogged) {
    missingTokenLogged = true;
    console.error(
      "STATS_TOKEN is not configured: every read route answers 401 until it is set (wrangler secret put STATS_TOKEN).",
    );
  }
  const credentials = bearerCredentials(c.req.header("Authorization"));
  // The comparison always runs, so a request takes the same path whether the
  // secret is set or not; only its result is ignored when it is missing.
  const matches = await timingSafeEqualStrings(credentials ?? "", token ?? "");
  if (!token || credentials === null || !matches) {
    return c.json({ error: "unauthorized" }, 401, {
      "WWW-Authenticate": "Bearer",
    });
  }
  await next();
};
