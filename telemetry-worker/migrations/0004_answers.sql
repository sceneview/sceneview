-- 0004_answers
-- What became of each tool call: did the tool have an answer, and how long was it.
--
--   outcome      — 'found', 'partial' (some of the names asked for), 'not_found'
--                  or 'error'. NULL for "init" events and for servers released
--                  before this column.
--   answer_size  — length of the answer in characters, already rounded up by the
--                  sender to 0, 1000, 2000, 4000… 256000. The exact length is
--                  never sent: it would tell which page was read.
--
-- Apply this BEFORE deploying the worker that writes these columns: without them
-- every insert fails and the events are lost.

ALTER TABLE events ADD COLUMN outcome     TEXT;
ALTER TABLE events ADD COLUMN answer_size INTEGER;
