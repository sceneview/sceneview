-- Only this migration creates the counter. Live requests can only update it.
CREATE TABLE ask_budget (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  last_day TEXT NOT NULL,
  day_used INTEGER NOT NULL CHECK (day_used >= 0),
  month_used INTEGER NOT NULL CHECK (month_used >= day_used),
  day_limit INTEGER NOT NULL CHECK (day_limit >= 0),
  month_limit INTEGER NOT NULL CHECK (month_limit >= 0)
) STRICT;

INSERT INTO ask_budget VALUES (1, date('now'), 0, 0, 50, 500);

-- Use the primary database's UTC clock for both periods in the same statement.
-- A malformed or future date must never be mistaken for a rollover.
CREATE VIEW current_ask_budget AS
SELECT id, today, day_limit, month_limit,
  CASE WHEN last_day = today THEN day_used ELSE 0 END AS used_today,
  CASE WHEN substr(last_day, 1, 7) = substr(today, 1, 7) THEN month_used ELSE 0 END AS used_this_month
FROM ask_budget CROSS JOIN (SELECT date('now') AS today)
WHERE id = 1 AND last_day = date(last_day, '+0 days') AND last_day <= today
  AND day_used >= 0 AND month_used >= day_used AND day_limit >= 0 AND month_limit >= 0;
