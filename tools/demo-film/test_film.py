"""Exercise the actual encoder, including uneven part boundaries, without an Android GPU."""

from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch

import film


class FilmTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.raw = root / "test.rgba"
        settings = patch.multiple(film, WIDTH=80, HEIGHT=100, OUTPUT=root / "film", CLIPS=root / "clips")
        settings.start()
        self.addCleanup(settings.stop)

    def frame(self, look, index):
        # A different gray level at each instant and a red band at the bottom.
        level = (165 if look == "day" else 85) + (index * 17) % 70
        top = bytes([level, level, level, 255]) * (film.WIDTH * film.HEIGHT // 2)
        return top + bytes([225, 15, index, 255]) * (film.WIDTH * film.HEIGHT // 2)

    def test_two_laps_and_posters(self):
        total = 61
        for look in film.LOOKS:
            for part in reversed(range(film.PARTS)):
                first, end = part * total // film.PARTS, (part + 1) * total // film.PARTS
                self.raw.write_bytes(b"".join(self.frame(look, i) for i in range(first, end)))
                film.encode(self.raw, look, part, first, end, total)
        film.assemble()
        # Check the image at each timestamp, even when the parts arrived out of order.
        values = film.ffmpeg("-i", film.OUTPUT / "canyon-flight.mp4", "-vf", "crop=2:2:0:0,format=gray",
                             "-f", "rawvideo", "pipe:1", stdout=subprocess.PIPE).stdout[::4]
        expected = [self.frame(look, i)[0] for look in film.LOOKS for i in range(total)]
        self.assertEqual(len(values), len(expected))
        for actual, level in zip(values, expected):
            self.assertAlmostEqual(actual, level, delta=4)
        for look in film.LOOKS:
            image = film.ffmpeg("-i", film.OUTPUT / f"canyon-{look}.png", "-pix_fmt", "rgba",
                                "-f", "rawvideo", "pipe:1", stdout=subprocess.PIPE).stdout
            self.assertEqual(self.frame(look, 45), image)

    def test_short_transfer(self):
        self.raw.write_bytes(self.frame("day", 0))
        with self.assertRaisesRegex(ValueError, "Incomplete"):
            film.encode(self.raw, "day", 0, 0, 2, 8)

    def test_parked_camera(self):
        self.raw.write_bytes(self.frame("day", 0) * 8)
        film.encode(self.raw, "day", 0, 0, 8, 32)
        with self.assertRaisesRegex(ValueError, "No motion"):
            film.check_motion(film.CLIPS / "day-0.mp4", 8)

    def test_solid_color(self):
        self.raw.write_bytes(bytes([140, 50, 210, 255]) * film.WIDTH * film.HEIGHT)
        film.encode(self.raw, "day", 0, 0, 1, 4)
        with self.assertRaisesRegex(ValueError, "Blank"):
            film.check_motion(film.CLIPS / "day-0.mp4", 1)
