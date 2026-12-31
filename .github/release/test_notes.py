import unittest

from notes import LIMIT, notes

LOG = "# Changelog\n\n## Unreleased\n\n## v4.2.10 — 2026-01-02\n\n- Ten.\n\n## v4.2.1 — 2026-01-01\n\n### Fixed\n\n- One.\n"


class NotesTest(unittest.TestCase):
    def test_one_version_only(self):
        self.assertEqual(notes(LOG, "4.2.1"), "### Fixed\n\n- One.\n")
        self.assertEqual(notes(LOG, "4.2.10"), "- Ten.\n")

    def test_the_introduction_comes_first(self):
        self.assertEqual(notes(LOG, "4.2.10", "Hello.\n\n"), "Hello.\n\n- Ten.\n")

    def test_a_missing_or_empty_section_stops_the_release(self):
        for version in ("4.2", "9.9.9"):
            with self.assertRaises(SystemExit):
                notes(LOG, version)

    def test_long_notes_are_cut_at_a_line_and_say_where_the_rest_is(self):
        text = notes("## v1.0.0\n" + "- line\n" * 30_000, "1.0.0")
        self.assertLessEqual(len(text), LIMIT)
        self.assertIn("- line\n\nThe rest of the notes is in", text)


if __name__ == "__main__":
    unittest.main()
