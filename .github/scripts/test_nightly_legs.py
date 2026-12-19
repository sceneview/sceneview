"""Offline tests for nightly_legs.py: real job shapes, no network."""
import unittest

from nightly_legs import MAX_ATTEMPTS, another_night_running, describe, rerun_decision, wait_before

NO_RUNNER = [
    {"message": "The job was not acquired by Runner of type hosted even after multiple attempts"},
    {"message": "Due to capacity constraints, jobs targeting macOS arm64 runners may experience longer queue times."},
]
STEP = [{"name": "Run UI screenshot tests", "conclusion": "failure"}]


def job(name, conclusion, steps=(), runner_id=0, labels=("macos-latest",), job_id=1):
    return {"id": job_id, "name": name, "conclusion": conclusion, "steps": list(steps),
            "runner_id": runner_id, "labels": list(labels)}


OK = job("Lint", "success", STEP, 7)
SKIPPED = job("Web", "skipped")
STARVED = job("iOS screenshot tests", "cancelled")
FAILED = job("AR replay", "failure", STEP, 9)
RED = {"conclusion": "failure", "run_attempt": 1}


def no_runner(_job_id):
    return NO_RUNNER


def silent(_job_id):
    return []


class RerunDecision(unittest.TestCase):
    def test_a_night_whose_only_bad_legs_never_started_is_rerun(self):
        self.assertTrue(rerun_decision(RED, [OK, SKIPPED, STARVED], no_runner)[0])

    def test_a_real_failure_is_never_rerun_even_next_to_a_starved_leg(self):
        again, reason = rerun_decision(RED, [OK, STARVED, FAILED], no_runner)
        self.assertFalse(again)
        self.assertIn("AR replay", reason)
        self.assertNotIn("iOS", reason)

    def test_a_leg_cancelled_by_someone_is_not_mistaken_for_a_missing_runner(self):
        self.assertFalse(rerun_decision(RED, [STARVED], silent)[0])

    def test_a_leg_that_ran_then_got_cancelled_counts_as_a_failure(self):
        ran = job("iOS screenshot tests", "cancelled", STEP, 12)
        self.assertFalse(rerun_decision(RED, [ran], no_runner)[0])

    def test_reruns_are_bounded(self):
        last = {"conclusion": "failure", "run_attempt": MAX_ATTEMPTS}
        self.assertFalse(rerun_decision(last, [STARVED], no_runner)[0])

    def test_a_green_night_is_left_alone(self):
        self.assertFalse(rerun_decision({"conclusion": "success"}, [OK, SKIPPED], no_runner)[0])


class Wait(unittest.TestCase):
    def test_the_first_rerun_is_immediate_and_the_last_fits_the_job_timeout(self):
        waits = [wait_before({"run_attempt": n}, 900) for n in range(1, MAX_ATTEMPTS)]
        self.assertEqual(waits, [0, 900, 1800])
        self.assertLess(max(waits), 45 * 60)


class AnotherNight(unittest.TestCase):
    def test_a_night_under_way_is_seen_but_the_night_itself_and_finished_ones_are_not(self):
        mine, over = {"id": 5, "status": "completed"}, {"id": 4, "status": "completed"}
        self.assertFalse(another_night_running(mine, [mine, over]))
        for status in ("queued", "in_progress"):
            self.assertTrue(another_night_running(mine, [{"id": 6, "status": status}, mine, over]))


class Describe(unittest.TestCase):
    def test_the_report_names_what_was_never_tested(self):
        lines = describe([OK, SKIPPED, STARVED, FAILED], no_runner)
        self.assertEqual(len(lines), 2)
        self.assertIn("never started", lines[0])
        self.assertIn("`macos-latest`", lines[0])
        self.assertEqual(lines[1], "- AR replay: **failure**")


if __name__ == "__main__":
    unittest.main()
