/**
 * The daily cron job (`[triggers]` in wrangler.toml): counts yesterday's events
 * (UTC) into `daily_rollups`, then deletes the raw events older than 90 days.
 * Running it twice the same day is safe: INSERT OR REPLACE writes the same rows.
 *
 * `filter` is SQL from `audienceFilter`: rollups are kept forever and hold no
 * install ID, so our own events must be left out here or never.
 */
export async function rollupYesterday(db: D1Database, filter: string): Promise<void> {
  await db
    .prepare(
      `INSERT OR REPLACE INTO daily_rollups (date, event, client, mcp_ver, tier, tool, count)
       SELECT date(ingested), event, client, mcp_ver, tier, COALESCE(tool, ''), COUNT(*)
       FROM events
       WHERE ingested >= date('now', '-1 day') AND ingested < date('now')${filter}
       GROUP BY date(ingested), event, client, mcp_ver, tier, COALESCE(tool, '')`,
    )
    .run();
  await db.prepare(`DELETE FROM events WHERE ingested < datetime('now', '-90 days')`).run();
}
