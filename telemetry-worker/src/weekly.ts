/** The week in one answer: who used the server, what they asked, what they got. */

/** One line per tool, outcome and size step. */
interface AnswerRow {
  tool: string;
  outcome: string | null;
  answer_size: number | null;
  calls: number;
}

interface Totals {
  installs: number;
  installs_that_called: number;
  sessions: number;
  calls: number;
}

const DAY_MS = 86_400_000;
const isoDay = (date: Date) => date.toISOString().slice(0, 10);

/**
 * The Monday-to-Monday week (UTC) that holds `day`, or the last complete one
 * before `now` when no day is given. Null for a day that does not exist.
 */
export function weekOf(day: string | undefined, now = new Date()): { from: string; to: string } | null {
  if (day !== undefined && !/^\d{4}-\d{2}-\d{2}$/.test(day)) return null;
  const date = day === undefined ? new Date(now.getTime() - 7 * DAY_MS) : new Date(`${day}T00:00:00Z`);
  if (Number.isNaN(date.getTime()) || (day !== undefined && isoDay(date) !== day)) return null;
  const monday = new Date(date.getTime() - ((date.getUTCDay() + 6) % 7) * DAY_MS);
  return { from: isoDay(monday), to: isoDay(new Date(monday.getTime() + 7 * DAY_MS)) };
}

/** Sizes of a set of answers: half are at most `typical`, none is above `largest`. */
function sizes(rows: AnswerRow[]): { typical: number | null; largest: number | null } {
  const known = rows
    .filter((row) => row.answer_size !== null)
    .sort((a, b) => (a.answer_size ?? 0) - (b.answer_size ?? 0));
  const count = known.reduce((sum, row) => sum + row.calls, 0);
  let seen = 0;
  for (const row of known) {
    seen += row.calls;
    if (seen * 2 >= count) {
      return { typical: row.answer_size, largest: known.at(-1)?.answer_size ?? null };
    }
  }
  return { typical: null, largest: null };
}

function answers(rows: AnswerRow[]) {
  const count = (outcome: string | null) =>
    rows.reduce((sum, row) => (row.outcome === outcome ? sum + row.calls : sum), 0);
  return {
    found: count("found"),
    partial: count("partial"),
    not_found: count("not_found"),
    error: count("error"),
    /** From servers released before outcomes were sent. */
    not_reported: count(null),
    size: sizes(rows),
  };
}

export async function weeklyReport(
  db: D1Database,
  week: { from: string; to: string },
  /** Extra conditions, each starting with ` AND`. */
  filter: string,
) {
  const where = `ingested >= ? AND ingested < ?${filter}`;
  const totals = (from: string, to: string) =>
    db
      .prepare(
        `SELECT COUNT(DISTINCT install_id) AS installs,
                COUNT(DISTINCT CASE WHEN event = 'tool' THEN install_id END) AS installs_that_called,
                COUNT(CASE WHEN event = 'init' THEN 1 END) AS sessions,
                COUNT(CASE WHEN event = 'tool' THEN 1 END) AS calls
         FROM events WHERE ${where}`,
      )
      .bind(from, to)
      .first<Totals>();
  const before = isoDay(new Date(Date.parse(`${week.from}T00:00:00Z`) - 7 * DAY_MS));

  const [thisWeek, weekBefore, answerRows, toolInstalls, clients] = await Promise.all([
    totals(week.from, week.to),
    totals(before, week.from),
    db
      .prepare(
        `SELECT tool, outcome, answer_size, COUNT(*) AS calls
         FROM events WHERE event = 'tool' AND tool IS NOT NULL AND ${where}
         GROUP BY tool, outcome, answer_size`,
      )
      .bind(week.from, week.to)
      .all<AnswerRow>(),
    db
      .prepare(
        `SELECT tool, COUNT(DISTINCT install_id) AS installs
         FROM events WHERE event = 'tool' AND tool IS NOT NULL AND ${where}
         GROUP BY tool`,
      )
      .bind(week.from, week.to)
      .all<{ tool: string; installs: number }>(),
    db
      .prepare(
        `SELECT client,
                COUNT(DISTINCT install_id) AS installs,
                COUNT(DISTINCT CASE WHEN event = 'tool' THEN install_id END) AS installs_that_called,
                COUNT(CASE WHEN event = 'init' THEN 1 END) AS sessions,
                COUNT(CASE WHEN event = 'tool' THEN 1 END) AS calls
         FROM events WHERE ${where}
         GROUP BY client ORDER BY calls DESC, sessions DESC LIMIT 20`,
      )
      .bind(week.from, week.to)
      .all<Totals & { client: string }>(),
  ]);

  const tools = toolInstalls.results
    .map(({ tool, installs }) => {
      const rows = answerRows.results.filter((row) => row.tool === tool);
      return { tool, calls: rows.reduce((sum, row) => sum + row.calls, 0), installs, ...answers(rows) };
    })
    .sort((a, b) => b.calls - a.calls || a.tool.localeCompare(b.tool));

  return {
    week,
    totals: thisWeek,
    week_before: weekBefore,
    answers: answers(answerRows.results),
    tools,
    clients: clients.results,
  };
}
