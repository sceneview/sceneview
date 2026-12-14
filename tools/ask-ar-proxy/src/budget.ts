// The subset of the D1 binding used by this Worker.
export interface BudgetDatabase {
  prepare(sql: string): { first(): Promise<Record<string, unknown> | null> };
}

// One conditional write at the primary. Only its returned row authorizes a call.
const reserve = `
  UPDATE ask_budget SET
    last_day = budget.today,
    day_used = budget.used_today + 1,
    month_used = budget.used_this_month + 1
  FROM current_ask_budget AS budget
  WHERE ask_budget.id = budget.id
    AND budget.used_today < budget.day_limit AND budget.used_this_month < budget.month_limit
  RETURNING last_day
`;

export async function reserveCall(db: BudgetDatabase): Promise<{ day: string } | "exhausted" | "unavailable"> {
  try {
    const row = await db.prepare(reserve).first();
    if (row !== null) {
      // Discard a late acknowledgement at UTC midnight instead of carrying a slot forward.
      const day = new Date().toISOString().slice(0, 10);
      return row.last_day === day ? { day } : "unavailable";
    }
    const limit = await db.prepare(`
      SELECT 1 AS exhausted FROM current_ask_budget
      WHERE used_today >= day_limit OR used_this_month >= month_limit
    `).first();
    return limit?.exhausted === 1 ? "exhausted" : "unavailable";
  } catch {
    return "unavailable";
  }
}
