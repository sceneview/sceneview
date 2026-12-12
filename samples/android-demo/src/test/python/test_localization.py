"""Localization contracts for the demo, independent of the Android toolchain."""
from collections import Counter
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

MAIN = Path(__file__).resolve().parents[2] / "main"


def resources(directory):
    result = {}
    for path in directory.glob("*.xml"):
        for entry in ET.parse(path).getroot():
            if entry.tag in {"string", "plurals", "string-array"}:
                key = (entry.tag, entry.attrib["name"])
                if key in result:
                    raise AssertionError(f"Duplicate resource: {key}")
                result[key] = entry
    return result


def format_arguments(text):
    return Counter(re.findall(r"%(?:\d+\$)?[\d.]*[a-zA-Z]", text.replace("%%", "")))


class LocalizationTest(unittest.TestCase):
    def test_french_covers_every_translatable_default_resource(self):
        default = resources(MAIN / "res/values")
        french = resources(MAIN / "res/values-fr")
        expected = {key for key, entry in default.items()
                    if entry.get("translatable") != "false"}
        self.assertEqual(set(), expected - french.keys(), "Missing French resources")
        self.assertEqual(set(), french.keys() - default.keys(), "Unknown French resources")

    def test_french_keeps_format_arguments_and_plural_quantities(self):
        default = resources(MAIN / "res/values")
        for key, translated in resources(MAIN / "res/values-fr").items():
            original = default[key]
            if original.tag == "string":
                pairs = [(original, translated)]
            elif original.tag == "plurals":
                en = {item.attrib["quantity"]: item for item in original}
                fr = {item.attrib["quantity"]: item for item in translated}
                self.assertEqual(en.keys(), fr.keys(), key)
                pairs = [(en[q], fr[q]) for q in en]
            else:
                self.assertEqual(len(original), len(translated), key)
                pairs = zip(original, translated)
            for source, target in pairs:
                self.assertTrue(target.text, key)
                self.assertEqual(format_arguments("".join(source.itertext())),
                                 format_arguments("".join(target.itertext())), key)

    def test_main_text_calls_do_not_introduce_literal_ui_copy(self):
        # These two developer-only controls deliberately use English (D-01).
        qa_controls = {"common/ForcedCloudAnchorScenario.kt", "common/ForcedTrackingFailure.kt"}
        violations = []
        for path in (MAIN / "java/io/github/sceneview/demo").rglob("*.kt"):
            if path.relative_to(MAIN / "java/io/github/sceneview/demo").as_posix() in qa_controls:
                continue
            # Remove comments while preserving quoted strings; a comment containing Text("...")
            # must not hide or falsely flag a subsequent call.
            source = re.sub(r'"(?:\\.|[^"\\])*"|/\*[\s\S]*?\*/|//[^\n]*',
                            lambda m: m[0] if m[0].startswith('"') else "\n" * m[0].count("\n"),
                            path.read_text())
            for match in re.finditer(r'(?<![\w])Text\s*\(\s*(?:text\s*=\s*)?"', source):
                violations.append(f"{path.name}:{source.count(chr(10), 0, match.start()) + 1}")
        self.assertEqual([], violations, "Use stringResource/getString for visible copy")

    def test_string_references_exist_in_both_languages(self):
        default = resources(MAIN / "res/values")
        french = resources(MAIN / "res/values-fr")
        violations = []
        for path in (MAIN / "java").rglob("*.kt"):
            source = re.sub(r'"(?:\\.|[^"\\])*"|/\*[\s\S]*?\*/|//[^\n]*',
                            lambda m: m[0] if m[0].startswith('"') else "", path.read_text())
            for name in set(re.findall(r"(?<![\w.])R\.string\.(\w+)", source)):
                key = ("string", name)
                if key not in default:
                    violations.append(f"{path.name}: unknown {name}")
                elif default[key].get("translatable") != "false" and key not in french:
                    violations.append(f"{path.name}: missing French {name}")
        self.assertEqual([], violations)

    def test_kotlin_imports_are_not_duplicated(self):
        for path in (MAIN.parents[0]).rglob("*.kt"):
            imports = [line for line in path.read_text().splitlines() if line.startswith("import ")]
            self.assertEqual(len(imports), len(set(imports)), str(path))

    def test_android_apostrophes_are_escaped(self):
        for locale in ("values", "values-fr"):
            for key, entry in resources(MAIN / "res" / locale).items():
                for text in entry.itertext():
                    # Android permits unescaped apostrophes inside double-quoted strings.
                    if not (text.startswith('"') and text.endswith('"')):
                        self.assertNotRegex(text, r"(?<!\\)'", f"{locale}: {key}")

    def test_shared_update_prompts_have_french_overrides(self):
        shared = resources(MAIN.parents[2] / "common/src/main/res/values")
        french = resources(MAIN / "res/values-fr")
        self.assertTrue(shared, "The shared update prompts must be inspected")
        self.assertFalse(shared.keys() - french.keys())

    def test_english_and_french_are_packaged(self):
        gradle = (MAIN.parents[1] / "build.gradle").read_text()
        self.assertRegex(gradle, r"localeFilters\s*\+=\s*\[\s*'en-rUS',\s*'fr'\s*\]")
        self.assertRegex(gradle, r"bundle\s*\{\s*language\s*\{\s*enableSplit\s*=\s*false\b")


if __name__ == "__main__":
    unittest.main()
