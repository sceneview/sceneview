"""Check replay workflow wiring and exercise the shell scripts' embedded Python offline."""
import copy
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


def embedded_python(name):
    source = (ROOT / ".claude/scripts" / name).read_text()
    return re.search(r"python3[^\n]*<<'PY'\n(.*?)\nPY", source, re.S).group(1)


class ReplayWorkflowTest(unittest.TestCase):
    def test_scheduled_caller_selects_gpus_before_weekly_default(self):
        workflows = ROOT / ".github/workflows"
        ci = (workflows / "ci.yml").read_text()
        replay = (workflows / "ar-emulator.yml").read_text()
        self.assertIn("""gpus: '["guest"]'""", ci)
        # A reusable workflow sees the nightly caller's event_name ('schedule') too.
        matrix = next(line for line in replay.splitlines() if line.strip().startswith("gpu:"))
        self.assertIn("fromJSON(inputs.gpus ||", matrix)
        self.assertIn("""github.event_name == 'schedule' && '["swiftshader_indirect","guest"]'""", matrix)


class ReplaySummaryCase(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.out = Path(self.tmp.name)
        self.summary = self.out / "ar-qa-summary.json"

    def merge(self, demos, missing="", in_progress=None, advisory=False):
        (self.out / "ar-shard-0.json").write_text(json.dumps({
            "demos": demos, "plannedDemos": [d["key"] for d in demos],
            "inProgress": in_progress,
        }))
        env = dict(os.environ, OUT_DIR=str(self.out), LOCAL_SUMMARY=str(self.summary),
                   SHARD_COUNT="1", MISSING_SHARDS=missing,
                   AR_MODEL_CHECKS_ADVISORY="1" if advisory else "0")
        result = subprocess.run([sys.executable, "-c", embedded_python("ar-replay-qa.sh")],
                                env=env, text=True, capture_output=True, check=True)
        return result.stdout.strip(), json.loads(self.summary.read_text())

    def verdict(self, overlay=False):
        step_summary = self.out / "step-summary.md"
        step_summary.write_text("")
        result = subprocess.run([
            sys.executable, "-c", embedded_python("ar-emulator-ci.sh"),
            str(self.summary), "1", "0", "ar-splat-room",
        ], env=dict(os.environ, GITHUB_STEP_SUMMARY=str(step_summary),
                    AR_OVERLAY_PAUSE="1" if overlay else "0"),
            text=True, capture_output=True)
        self.assertEqual("", result.stderr)
        self.assertIn(step_summary.read_text(), result.stdout)
        return result.returncode, (self.out / "verdict.txt").read_text().strip(), step_summary.read_text()

    def demo(self, verdict="replayed", frames=40, passed=True):
        return {
            "id": "ar-splat-room", "key": "ar-splat-room", "verdict": verdict,
            "replayedFrames": frames, "attempt": 1,
            "checks": [{"check": "ANCHOR", "passed": passed}],
            "metrics": {"firstPlaneFrame": 20, "trackedAnchors": int(passed),
                        "visibleModels": 0, "coverage": 0},
        }

    def overlay_demo(self):
        demo = self.demo()
        demo.update(id="ar-image", key="ar-image@overlay.mp4", overlayPause={
            "blackBelow": 0.02, "minUnder": 2, "minAfter": 4,
            "cameraMs": 6000,
            "rows": [dict(overlay=i, under=40, after=120, blackUnder=0, blackAfter=0, blackLate=0,
                          firstAfterMs=15, maxGapMs=40, firstFreshMs=35,
                          skipped=0, freshAfter=3, cameraRecovered=True, pausedMs=1050) for i in range(1, 11)],
        })
        return demo


class ReplayReportingTest(ReplaySummaryCase):
    def test_successful_retry_keeps_both_attempts_and_reports_flakiness(self):
        first = self.demo("failed", frames=330, passed=False)
        second = self.demo()
        second["attempt"] = 2
        retried = copy.deepcopy(second)
        retried.update(verdict="flaky-retried", attempts=[first, second])
        status, merged = self.merge([retried])
        self.assertEqual("pass", status)
        self.assertEqual((1, 1, 1, 0), (merged["passed"], merged["replayed"], merged["flakyRetried"], merged["failed"]))
        self.assertEqual([first, second], merged["demos"][0]["attempts"])
        code, kind, table = self.verdict()
        self.assertEqual((0, "pass"), (code, kind))
        for expected in ["flaky-retried", "attempt 1 | failed", "attempt 2 | replayed", "❌anchor", "✅anchor"]:
            self.assertIn(expected, table)

    def test_failed_retry_stays_red(self):
        failed = self.demo("failed", passed=False)
        failed["attempts"] = [self.demo("failed", passed=False), self.demo("failed", passed=False)]
        status, merged = self.merge([failed])
        self.assertEqual(("fail", 1, 0), (status, merged["failed"], merged["passed"]))
        self.assertEqual((1, "fail"), self.verdict()[:2])

    def test_crash_during_retry_cannot_erase_the_persisted_first_failure(self):
        first = self.demo("failed", passed=False)
        first["attempts"] = [self.demo("failed", passed=False)]
        status, merged = self.merge([first], in_progress="ar-splat-room")
        self.assertEqual(("fail", 1), (status, merged["failed"]))
        self.assertEqual((1, "fail"), self.verdict()[:2])

    def test_crash_and_brightness_failure_are_red(self):
        for verdict in ["crashed", "failed"]:
            demo = self.demo(verdict, passed=False)
            demo["checks"] = [{"check": "SCENE_BRIGHTNESS", "passed": False}]
            self.assertEqual("fail", self.merge([demo])[0])
            self.assertEqual((1, "fail"), self.verdict()[:2])

    def test_missing_camera_image_is_red_even_after_frames_advance(self):
        demo = self.demo("failed")
        demo["checks"] += [
            {"check": "NO_CAMERA_IMAGE", "passed": False},
            {"check": "BACKGROUND_TEXTURE", "passed": False},
        ]
        demo["capture"] = None
        status, merged = self.merge([demo])
        self.assertEqual(("fail", [demo]), (status, merged["demos"]))
        code, kind, table = self.verdict()
        self.assertEqual((1, "fail"), (code, kind))
        self.assertIn("❌no_camera_image", table)
        self.assertIn("❌background_texture", table)

    def test_pixel_checks_are_advisory_only_where_nothing_is_drawn(self):
        # Run 50806314699: swiftshader_indirect drew ar-face's camera feed as a flat image (#5956).
        def failing(*checks, verdict="failed"):
            demo = self.demo(verdict)
            demo["checks"] += [{"check": check, "passed": False} for check in checks]
            return demo

        blank = failing("NO_CAMERA_IMAGE", "BACKGROUND_TEXTURE")
        self.assertEqual("fail", self.merge([blank])[0])
        status, merged = self.merge([self.demo(), dict(blank, id="ar-face", key="ar-face")], advisory=True)
        self.assertEqual(("skip", 0, 1), (status, merged["failed"], merged["skipped"]))
        self.assertIn("-gpu guest", next(d for d in merged["demos"] if d["id"] == "ar-face")["reason"])
        self.assertEqual((0, "pass"), self.verdict()[:2])
        # A real AR failure, a dark scene or a crash stays red next to a blank image.
        for demo in [failing("NO_CAMERA_IMAGE", "ANCHOR"), failing("NO_CAMERA_IMAGE", "SCENE_BRIGHTNESS"),
                     failing("NO_CAMERA_IMAGE", verdict="crashed")]:
            self.assertEqual("fail", self.merge([demo], advisory=True)[0])

    def test_zero_frames_and_missing_shards_cannot_pass(self):
        self.assertEqual("skip", self.merge([self.demo("skipped", frames=0)])[0])
        self.assertEqual((1, "fail"), self.verdict()[:2])
        self.assertEqual("shardloss", self.merge([self.demo()], missing="1")[0])
        self.assertEqual((1, "infra"), self.verdict()[:2])

    def test_overlay_counts_and_totals_survive_merge_and_fail_on_either_phase(self):
        for field in [None, "blackUnder", "blackAfter"]:
            with self.subTest(field=field):
                demo = self.overlay_demo()
                demo["overlayPause"]["rows"][3]["skipped"] = 1
                if field:
                    demo["overlayPause"]["rows"][3][field] = 1
                _, merged = self.merge([self.demo(), demo])
                replay = next(d for d in merged["demos"] if d["key"] == demo["key"])
                self.assertEqual(1, replay["overlayPause"]["rows"][3]["skipped"])
                code, kind, table = self.verdict(overlay=True)
                self.assertEqual((1, "fail") if field else (0, "pass"), (code, kind))
                counts = f"{int(field == 'blackUnder')} | {int(field == 'blackAfter')}"
                self.assertIn(f"| 4 | {counts} | 0 | 40 | 120 | 1 | 3 | 1050 | 15 | 40 | 35 | True |", table)
                self.assertIn(f"| Total | {counts} | 0 | 400 | 1200 | 1 | 30 | 10500 | — | — | — | — |", table)

    def test_previous_overlay_schema_keeps_verdict_and_marks_black_late_total_unavailable(self):
        for legacy_rows, black_after in [(10, 1), (1, 0)]:
            with self.subTest(legacy_rows=legacy_rows):
                demo = self.overlay_demo()
                rows = demo["overlayPause"]["rows"]
                rows[0].update(blackLate=2, blackAfter=black_after)
                for row in rows[-legacy_rows:]:
                    del row["blackLate"], row["firstFreshMs"]
                self.merge([self.demo(), demo])
                code, kind, table = self.verdict(overlay=True)
                self.assertEqual((1, "fail") if black_after else (0, "pass"), (code, kind))
                self.assertIn("| 10 | 0 | 0 | — | 40 | 120 |", table)
                self.assertIn(f"| Total | 0 | {black_after} | — | 400 | 1200 |", table)

    def test_healthy_overlay_counts_and_timings_from_run_49792609542(self):
        demo = self.overlay_demo()
        # Shard 3/5, overlay 1. Pause and camera fields are fixture defaults.
        demo["overlayPause"]["rows"][0].update(under=11, after=10, firstAfterMs=450, maxGapMs=867)
        _, merged = self.merge([self.demo(), demo])
        replay = next(d for d in merged["demos"] if d["key"] == demo["key"])
        self.assertEqual(demo["overlayPause"], replay["overlayPause"])
        code, kind, table = self.verdict(overlay=True)
        self.assertEqual((0, "pass"), (code, kind))
        self.assertIn("| 1 | 0 | 0 | 0 | 11 | 10 | 0 | 3 | 1050 | 450 | 867 |", table)
        self.assertNotIn("499", table)

    def test_late_and_missing_timings_are_diagnostic(self):
        demo = self.overlay_demo()
        rows = demo["overlayPause"]["rows"]
        rows[0].update(firstAfterMs=533, maxGapMs=867, skipped=2, under=2, after=4, firstFreshMs=0)
        rows[1].update(firstAfterMs=None, maxGapMs=None)
        self.merge([self.demo(), demo])
        code, kind, table = self.verdict(overlay=True)
        self.assertEqual((0, "pass"), (code, kind))
        self.assertIn("| 1 | 0 | 0 | 0 | 2 | 4 | 2 | 3 | 1050 | 533 | 867 | 0 |", table)
        self.assertIn("| 2 | 0 | 0 | 0 | 40 | 120 | 0 | 3 | 1050 | — | — |", table)

    def test_camera_recovery_decides_when_three_second_count_is_zero(self):
        for recovered in (True, False):
            with self.subTest(recovered=recovered):
                demo = self.overlay_demo()
                demo["overlayPause"]["rows"][0].update(
                    freshAfter=0, cameraRecovered=recovered, firstFreshMs=5999 if recovered else None, blackLate=2)
                self.merge([self.demo(), demo])
                code, kind, table = self.verdict(overlay=True)
                self.assertEqual((0, "pass") if recovered else (1, "fail"), (code, kind))
                first = "5999" if recovered else "—"
                self.assertIn(f"| 1 | 0 | 0 | 2 | 40 | 120 | 0 | 0 | 1050 | 15 | 40 | {first} | {recovered} |", table)
                self.assertIn("| Total | 0 | 0 | 2 |", table)
                self.assertIn("| 10 | 0 | 0 |", table)

    def test_camera_measurement_is_required_for_the_extended_window(self):
        demo = self.overlay_demo()
        for row in demo["overlayPause"]["rows"]:
            del row["cameraRecovered"]
        self.merge([self.demo(), demo])
        self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])
        del demo["overlayPause"]["cameraMs"]
        self.merge([self.demo(), demo])
        self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])

    def test_session_discontinuity_fails_even_with_ten_complete_rows(self):
        demo = self.overlay_demo()
        demo["overlayPause"]["failure"] = "ARCore session replaced"
        self.merge([self.demo(), demo])
        self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])

    def test_skipped_copies_cannot_fill_either_overlay_window(self):
        for under, after, expected in [(2, 4, "pass"), (1, 9, "fail"), (3, 3, "fail")]:
            with self.subTest(under=under, after=after):
                demo = self.overlay_demo()
                demo["overlayPause"]["rows"][3].update(under=under, after=after, skipped=1)
                self.merge([self.demo(), demo])
                self.assertEqual(expected, self.verdict(overlay=True)[1])

    def test_overlay_never_passes_with_missing_or_incomplete_measurement(self):
        self.merge([self.demo()])
        self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])
        demo = self.overlay_demo()
        demo["overlayPause"]["rows"].pop()
        demo["overlayPause"]["failure"] = "playbackStatus=FINISHED"
        self.merge([self.demo(), demo])
        code, kind, table = self.verdict(overlay=True)
        self.assertEqual((1, "fail"), (code, kind))
        self.assertIn("playbackStatus=FINISHED", table)
        for field in ["under", "after", "blackUnder", "blackAfter"]:
            with self.subTest(field=field):
                demo = self.overlay_demo()
                demo["overlayPause"]["rows"][0][field] = int(field.startswith("black"))
                self.merge([self.demo(), demo])
                self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])


class ReplayStallTest(ReplaySummaryCase):
    """The input timeout of run 50609847611: one replay, only for ARCore's own native pause."""
    PAUSE = ("com.google.ar.core.Session.nativePause < com.google.ar.core.Session.pause < "
             "io.github.sceneview.ar.arcore.ARSession.pause")
    ELSEWHERE = "com.google.android.filament.Fence.nWait < io.github.sceneview.SceneRenderer.destroy"
    TIMEOUT = "INSTRUMENTATION_RESULT: shortMsg=keyDispatchingTimedOut\n"
    KEY = "ar-image@overlay.mp4"

    def line(self, text, pid=5597, tag="ARReplayStall"):
        return f"12-20 10:00:51.400  {pid}  5640 W {tag}: {text}\n"

    def stall(self, logcat, instrumentation=TIMEOUT, demos=(), in_progress=KEY, attempt=1, earlier="",
              started=True):
        paths = [self.out / n for n in ("log.txt", "instr.txt", "first.json", f"ar-stall-0-{attempt}.json")]
        paths[0].write_text(earlier + (self.line("run started: 1 tests", tag="TestRunner") if started else "") + logcat)
        paths[1].write_text(instrumentation)
        paths[2].write_text(json.dumps({"demos": list(demos), "inProgress": in_progress}))
        paths[3].unlink(missing_ok=True)
        result = subprocess.run([sys.executable, str(ROOT / ".claude/scripts/ar-replay-stall.py"),
                                 str(paths[0]), str(len(earlier.encode())), *map(str, paths[1:])],
                                text=True, capture_output=True)
        self.assertEqual("", result.stderr)
        return result.returncode

    def blocked(self, frames, **kwargs):
        return self.line(f"main thread blocked 3500 ms at {frames}", **kwargs)

    def test_only_a_block_in_arcore_native_pause_is_replayed(self):
        self.assertEqual(0, self.stall(self.blocked(self.PAUSE)))
        self.assertEqual(0, self.stall(self.blocked(self.PAUSE) * 3, demos=[self.demo(), self.demo("alive")]))
        self.assertEqual(0, self.stall(self.blocked(self.ELSEWHERE) + self.line("main thread back after 2600 ms")
                                       + self.blocked(self.PAUSE)))
        started = self.line("run started: 1 tests", tag="TestRunner")
        for name, logcat, kwargs in [
            ("blocked elsewhere", self.blocked(self.ELSEWHERE), {}),
            ("no stack", "", {}),
            ("pause over, then elsewhere", self.blocked(self.PAUSE) + self.blocked(self.ELSEWHERE), {}),
            ("elsewhere, then the pause", self.blocked(self.ELSEWHERE) + self.blocked(self.PAUSE), {}),
            ("a stack left by a severed shard", "",
             {"earlier": started + self.blocked(self.PAUSE), "started": False}),
            ("a demo with too few frames", self.blocked(self.PAUSE), {"demos": [self.demo("skipped", frames=0)]}),
            ("a demo already retried", self.blocked(self.PAUSE), {"demos": [self.demo("flaky-retried")]}),
            ("pause over", self.blocked(self.PAUSE) + self.line("main thread back after 3900 ms"), {}),
            ("another process", self.blocked(self.PAUSE, pid=1), {}),
            ("an earlier shard", self.blocked(self.PAUSE)
             + self.line("run started: 1 tests", pid=6898, tag="TestRunner"), {}),
            ("a crash", self.blocked(self.PAUSE),
             {"instrumentation": "INSTRUMENTATION_RESULT: shortMsg=Process crashed."}),
            ("already red", self.blocked(self.PAUSE), {"demos": [self.demo("failed", passed=False)]}),
            ("finished", self.blocked(self.PAUSE), {"in_progress": None}),
        ]:
            with self.subTest(name):
                self.assertEqual(1, self.stall(logcat, **kwargs))

    def test_a_good_replay_after_the_stall_is_amber_with_both_attempts(self):
        self.stall(self.blocked(self.PAUSE))
        status, merged = self.merge([self.demo(), self.overlay_demo()])
        overlay = next(d for d in merged["demos"] if d["key"] == self.KEY)
        self.assertEqual(("pass", "flaky-retried", 1), (status, overlay["verdict"], merged["flakyRetried"]))
        self.assertEqual(["not-responding", "replayed"], [a["verdict"] for a in overlay["attempts"]])
        result, kind, table = self.verdict(overlay=True)
        self.assertEqual((0, "pass"), (result, kind))
        self.assertIn("attempt 1 | not-responding | the app stopped answering for 5 s at "
                      "com.google.ar.core.Session.nativePause", table)

    def test_a_bad_or_missing_replay_after_the_stall_stays_red(self):
        self.stall(self.blocked(self.PAUSE))
        black = self.overlay_demo()
        black["overlayPause"]["rows"][3]["blackAfter"] = 1
        black["verdict"] = "failed"
        self.assertEqual("fail", self.merge([self.demo(), black])[0])
        self.assertEqual((1, "fail"), self.verdict(overlay=True)[:2])
        self.assert_no_verdict_is_red("ARSession.pause (replayed once)")
        self.stall(self.blocked(self.ELSEWHERE), attempt=2)
        self.assert_no_verdict_is_red("(replayed once); then the app stopped answering for 5 s at com.google.android")

    def test_the_two_retries_do_not_add_up(self):
        self.stall(self.blocked(self.PAUSE))
        twice = self.overlay_demo()
        twice.update(verdict="flaky-retried", attempts=[self.demo("failed", passed=False), self.demo()])
        status, merged = self.merge([self.demo(), twice])
        overlay = next(d for d in merged["demos"] if d["key"] == self.KEY)
        self.assertEqual(("fail", [1, 2, 3]), (status, [a["attempt"] for a in overlay["attempts"]]))

    def test_a_timeout_outside_a_demo_is_reported_and_red_outside_the_pause(self):
        for frames, expected in [(self.PAUSE, "pass"), (self.ELSEWHERE, "fail")]:
            with self.subTest(frames):
                self.assertEqual(1, self.stall(self.blocked(frames), in_progress=None))
                status, merged = self.merge([self.demo(), self.overlay_demo()])
                self.assertEqual((expected, "outside a demo"), (status, merged["stalls"][0]["key"]))
                self.assertEqual(expected, self.verdict(overlay=True)[1])
        self.stall(self.blocked(self.PAUSE))
        self.stall(self.blocked(self.PAUSE), in_progress=None, attempt=2)
        self.assertEqual("fail", self.merge([self.demo(), self.overlay_demo()])[0])

    def test_a_block_elsewhere_names_the_call_and_stays_red(self):
        self.stall(self.blocked(self.ELSEWHERE))
        self.assert_no_verdict_is_red("the app stopped answering for 5 s at com.google.android.filament.Fence.nWait")

    def assert_no_verdict_is_red(self, reason):
        (self.out / "ar-shard-0.json").write_text(json.dumps({
            "demos": [self.demo()], "plannedDemos": ["ar-splat-room", self.KEY], "inProgress": self.KEY}))
        env = dict(os.environ, OUT_DIR=str(self.out), LOCAL_SUMMARY=str(self.summary),
                   SHARD_COUNT="1", MISSING_SHARDS="", AR_MODEL_CHECKS_ADVISORY="0")
        result = subprocess.run([sys.executable, "-c", embedded_python("ar-replay-qa.sh")],
                                env=env, text=True, capture_output=True, check=True)
        self.assertEqual("skip", result.stdout.strip())
        code, kind, table = self.verdict(overlay=True)
        self.assertEqual((1, "fail"), (code, kind))
        self.assertIn(reason, table)


if __name__ == "__main__":
    unittest.main()
