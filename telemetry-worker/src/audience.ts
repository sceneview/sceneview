import type { Env } from "./env.js";

/**
 * SQL that leaves out what is not a developer using the server:
 *
 * - our own test suite. Until sceneview-mcp 4.12, `mcp/src/telemetry.test.ts`
 *   sent its events here on every run, always as `claude-desktop` `0.11.0` with a
 *   new install ID. The real Claude Desktop introduces itself as `claude-ai`, and
 *   old branches still run that test;
 * - the maintainers' own machines, listed by install ID in `OWN_INSTALL_IDS`.
 */

const UUID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

const NOT_OUR_TESTS = ` AND NOT (client = 'claude-desktop' AND client_ver = '0.11.0')`;

export function audienceFilter(env: Pick<Env, "OWN_INSTALL_IDS">): string {
  // Only plain UUIDs reach the SQL text, so the secret cannot inject anything.
  const own = (env.OWN_INSTALL_IDS ?? "")
    .toLowerCase()
    .split(/[\s,]+/)
    .filter((id) => UUID.test(id));
  if (own.length === 0) return NOT_OUR_TESTS;
  const list = own.map((id) => `'${id}'`).join(", ");
  return `${NOT_OUR_TESTS} AND (install_id IS NULL OR lower(install_id) NOT IN (${list}))`;
}
