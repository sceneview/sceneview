"""What preview.yml plays on a screen, and what it calls wrong."""

import os
import runpy
import unittest
from unittest.mock import patch

import preview_gestures as gestures

TAP, DRAG = [("tap", 50, 43)], [("drag", 50, 43, 80, 43)]


class ParseTest(unittest.TestCase):
    def test_landscape_percentages_use_the_screen_being_filmed(self):
        with patch.dict(os.environ, PREVIEW_SIZE="952x426"):
            command = runpy.run_path(gestures.__file__)["command"]
        self.assertEqual(command([("drag", 50, 50, 75, 50)]), "input swipe 476 213 714 213 1500")

    def test_a_comma_waits_and_a_plus_does_not(self):
        steps = gestures.parse("tap 50 43, drag 50 43 80 43 + drag 50 43 20.5 43,pinch 0.5")
        self.assertEqual([[name for name, *_ in step] for step in steps], [["tap"], ["drag", "drag"], ["pinch"]])
        self.assertEqual(gestures.write(steps[1]), "drag 50 43 80 43 + drag 50 43 20.5 43")
        self.assertEqual(gestures.command(steps[1]), "input swipe 180 344 288 344 1500; input swipe 180 344 74 344 1500")

    def test_auto_is_a_list_like_another(self):
        self.assertEqual(gestures.parse("auto"), gestures.parse(gestures.AUTO))

    def test_editing_turns_the_object_between_two_taps_on_move(self):
        requested = gestures.parse("twist 120")
        xml = '<node content-desc="Move" bounds="[108,704][162,752]" />'
        enter, twist, leave = gestures.edit_steps(xml)
        self.assertEqual(gestures.command(enter), "input tap 135 728")
        self.assertEqual(enter, leave)
        self.assertEqual([twist], requested)
        self.assertEqual(gestures.edit_steps(xml.replace("Move", "Déplacer")), [enter, twist, leave])
        self.assertIn("--es gesture twist --ef degrees 120", gestures.command(twist))

    def test_what_is_not_a_gesture_never_reaches_the_shell(self):
        for text in ("", "tap 50", "tap 50 50; reboot", "tap 500 50", "pinch 9", "drag 1 2 3", "swipe 1 2 3 4", "tap 5 5,"):
            with self.subTest(text), self.assertRaises(ValueError):
                gestures.parse(text)


class VerdictTest(unittest.TestCase):
    def test_three_seconds_without_a_change(self):
        self.assertEqual(gestures.verdict([1.0, 3.0], up=2.0, now=5.9), "")
        self.assertEqual(gestures.verdict([1.0, 3.0], up=2.0, now=6.0), "calm")
        self.assertEqual(gestures.verdict([], up=2.0, now=5.0), "calm")

    def test_a_slow_emulator_gets_the_time_to_draw_what_a_phone_draws(self):
        slow, fast = [2.0 + n for n in range(46)], [2.0 + n / 8 for n in range(128)]
        self.assertEqual(gestures.verdict(slow[:20], up=2.0, now=21.5), "")
        self.assertEqual(gestures.verdict(slow, up=2.0, now=47.5), "moving")
        self.assertEqual(gestures.verdict(fast, up=2.0, now=17.9), "moving")

    def test_a_scene_that_always_moves_is_not_waited_for(self):
        self.assertEqual(gestures.verdict([4.9], up=2.0, now=5.1, lively=True), "moving")


class JudgeTest(unittest.TestCase):
    def judge(self, step, changes, calm=True, buzzes=0, **scene):
        return " / ".join(gestures.judge(step, changes, 2.0, 17.0, calm, buzzes, **scene))

    def test_a_screen_that_answers_and_comes_to_rest_is_fine(self):
        self.assertEqual(self.judge(DRAG, [0.8, 1.4, 2.6]), "")
        self.assertEqual(self.judge(TAP, []), "", "a tap beside everything changes nothing")
        self.assertEqual(self.judge(DRAG, [1.0], buzzes=2), "", "a piece may knock another one as it settles")

    def test_a_scene_that_shakes_on_its_own(self):
        # Select objects, sceneview#6169: a contact every few seconds here, four per second on a phone.
        said = self.judge(TAP, [1.9, 3.2, 4.0, 16.8], calm=False, buzzes=3)
        self.assertEqual(said, "still moving 15 s and 3 frames after the finger left / 3 vibrations with nobody touching")
        self.assertIn("as after the gesture before", self.judge(DRAG, [1.9, 16.8], calm=False, restless=True))

    def test_a_scene_that_always_moves_is_not_accused(self):
        self.assertEqual(self.judge(TAP, [0.5, 4.9], calm=False, buzzes=2, lively=True), "")

    def test_a_burst_of_vibrations(self):
        self.assertIn("20 vibrations", self.judge(TAP, [1.0], buzzes=20))

    def test_a_frozen_screen(self):
        self.assertIn("nothing", self.judge(DRAG, []))
        self.assertIn("frozen", self.judge(DRAG, [6.0]))


class CauseTest(unittest.TestCase):
    def test_what_closed_the_app(self):
        java = """
12-26 17:02:47.069  7662  7662 E AndroidRuntime: FATAL EXCEPTION: main
12-26 17:02:47.069  7662  7662 E AndroidRuntime: Process: io.github.sceneview.demo.qa, PID: 7662
12-26 17:02:47.069  7662  7662 E AndroidRuntime: java.lang.IllegalStateException: Node destroyed
12-26 17:02:47.069  7662  7662 E AndroidRuntime: \tat io.github.sceneview.node.Node"""
        native = """
12-26 17:02:47.069  8000  8000 F DEBUG   : pid: 7662, tid: 7700, name: FEngine::loop  >>> io.github.sceneview.demo.qa <<<
12-26 17:02:47.069  8000  8000 F DEBUG   : uid: 10167
12-26 17:02:47.069  8000  8000 F DEBUG   : signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0"""
        self.assertEqual(gestures.cause(java), "java.lang.IllegalStateException: Node destroyed")
        self.assertEqual(gestures.cause(native), "signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x0")
        self.assertEqual(gestures.cause(java.replace("sceneview.demo.qa", "another")), "")


if __name__ == "__main__":
    unittest.main()
