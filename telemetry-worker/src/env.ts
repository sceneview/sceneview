/** The worker's bindings (see wrangler.toml). The two secrets are explained in DEPLOY.md. */
export interface Env {
  DB: D1Database;
  RL_KV: KVNamespace;
  /** Bearer token of the read routes, which refuse every request while it is unset. */
  STATS_TOKEN?: string;
  /**
   * Install IDs of the maintainers' own machines, separated by commas. Their
   * events are stored but left out of the rollups, and of the read routes
   * unless `?include_own=1` is passed.
   */
  OWN_INSTALL_IDS?: string;
}
