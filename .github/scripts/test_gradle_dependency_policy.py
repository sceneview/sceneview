"""Offline policy checks; real Gradle resolution is exercised by the CI build jobs."""

import ast
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[2]


class DependencyPolicyTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        settings = (ROOT / "settings.gradle").read_text()
        # This list uses the common subset of Groovy and Python string literals.
        literals = re.search(r"def googleMavenGroups = (\[.*?\])", settings, re.S)
        cls.google_groups = [re.compile(pattern) for pattern in ast.literal_eval(literals[1])]

    def test_google_namespaces_include_markers_and_transitives(self):
        for group in (
            "androidx.compose", "androidx.compose.ui", "androidx.test.ext",
            "com.android.application", "com.android.tools.build", "com.android.billingclient",
            "com.google.ar", "com.google.ar.core", "com.google.ar.sceneform",
            "com.google.gms", "com.google.gms.google-services",
            "com.google.firebase", "com.google.firebase.crashlytics",
            "com.google.android.gms", "com.google.android.datatransport",
            "com.google.android.material", "com.google.android.odml", "com.google.android.play",
            "com.google.android.apps.common.testing.accessibility.framework",
            "com.google.mediapipe", "com.google.mlkit", "com.google.ai.edge.litert",
            "com.google.ai.edge.aicore", "com.google.testing.platform", "com.google.test.platform",
        ):
            with self.subTest(group=group):
                self.assertTrue(any(pattern.fullmatch(group) for pattern in self.google_groups))

    def test_central_dependencies_and_similar_prefixes_do_not_query_google(self):
        for group in (
            "com.google.android.filament", "com.google.guava", "com.google.code.gson",
            "com.google.protobuf", "com.google.errorprone", "com.google.j2objc",
            "com.google.auto.service", "com.google.crypto.tink", "com.google.devtools.ksp",
            "org.robolectric", "org.jetbrains.kotlin", "org.jetbrains.kotlinx",
            "org.gradle.toolchains", "org.gradle.toolchains.foojay-resolver-convention",
            "androidxyz", "com.androidish", "com.google.arthur", "com.google.android.player",
        ):
            with self.subTest(group=group):
                self.assertFalse(any(pattern.fullmatch(group) for pattern in self.google_groups))

    def test_diagnostics_extract_missing_coordinates(self):
        source = (ROOT / ".github/actions/setup-gradle/dependency-resolution-diagnostics.groovy").read_text()
        # The slashy Groovy literal has no slashes, so it is the same pattern in Python.
        pattern = re.compile(re.search(r"def coordinates = message =~ /(.*)/\n", source)[1])
        cases = {
            # Gradle's message for a plugin marker it could not fetch (#5584).
            "Plugin Repositories (could not resolve plugin artifact "
            "'org.jetbrains.kotlin.android:org.jetbrains.kotlin.android.gradle.plugin:2.4.21')":
                [("org.jetbrains.kotlin.android", "org.jetbrains.kotlin.android.gradle.plugin", "2.4.21")],
            "Could not resolve com.example:lib:1.2.3.": [("com.example", "lib", "1.2.3.")],
            "Could not find androidx.core:core:1.15.0.": [("androidx.core", "core", "1.15.0.")],
            "Could not GET 'https://repo.maven.apache.org/x' (com.example:lib:1.0)": [("com.example", "lib", "1.0")],
            "Could not resolve all files for configuration ':app:debugRuntimeClasspath'.": [],
        }
        for message, expected in cases.items():
            with self.subTest(message=message):
                self.assertEqual([m.groups() for m in pattern.finditer(message)], expected)


if __name__ == "__main__":
    unittest.main(verbosity=2)
