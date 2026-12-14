"""Offline policy checks; real Gradle resolution is exercised by the CI build jobs."""

import ast
import os
from pathlib import Path
import re
import shlex
import subprocess
import tempfile
import textwrap
import unittest


ROOT = Path(__file__).resolve().parents[2]


def shell_step(source, name):
    step = source.split(f"- name: {name}\n", 1)[1]
    lines = step.split("run: |\n", 1)[1].splitlines()
    indent = len(lines[0]) - len(lines[0].lstrip())
    script_lines = []
    for line in lines:
        if line.strip() and len(line) - len(line.lstrip()) < indent:
            break
        script_lines.append(line)
    return textwrap.dedent("\n".join(script_lines))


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

    def test_ci_options_preserve_existing_options_without_writing_user_home(self):
        action = (ROOT / ".github/actions/setup-gradle/action.yml").read_text()
        script = shell_step(action, "Configure CI repository retries and timeouts")
        for existing in ("", '-Dexample.keep="two words" -Xmx128m'):
            with self.subTest(existing=existing), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                env_file = root / "github-env"
                subprocess.run(
                    ["bash", "-euo", "pipefail", "-c", script], check=True,
                    env={
                        "PATH": os.environ["PATH"], "GITHUB_ENV": str(env_file),
                        "HOME": str(root / "home"), "GRADLE_USER_HOME": str(root / "gradle"),
                        "GRADLE_OPTS": existing,
                    },
                )
                line = env_file.read_text()
                self.assertTrue(line.startswith("GRADLE_OPTS=" + existing))
                options = shlex.split(line.removeprefix("GRADLE_OPTS="))
                self.assertEqual(options[:len(shlex.split(existing))], shlex.split(existing))
                properties = dict(option[2:].split("=", 1) for option in options if option.startswith("-D"))
                self.assertEqual(properties["org.gradle.internal.repository.max.tentatives"], "5")
                self.assertEqual(properties["org.gradle.internal.repository.initial.backoff"], "2000")
                self.assertEqual(properties["org.gradle.internal.http.connectionTimeout"], "60000")
                self.assertEqual(properties["org.gradle.internal.http.socketTimeout"], "60000")
                self.assertNotIn("org.gradle.internal.repository.max.retries", properties)
                self.assertEqual(list(root.iterdir()), [env_file])

    def test_failed_writer_purge_handles_absence_and_propagates_api_errors(self):
        workflow = (ROOT / ".github/workflows/ci.yml").read_text()
        script = shell_step(workflow, "Delete the failed writer's exact main cache entry")
        for ids, list_status, delete_status, expected_deletes, expected_status in (
            ("", 0, 0, [], 0),
            ("123\n456\n", 0, 0, ["123", "456"], 0),
            ("", 22, 0, [], 22),
            ("123\n", 0, 23, ["123"], 23),
        ):
            with self.subTest(ids=ids, list_status=list_status, delete_status=delete_status), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                gh = root / "gh"
                gh.write_text(textwrap.dedent('''\
                    #!/usr/bin/env python3
                    import os, sys
                    from pathlib import Path
                    args = sys.argv[1:]
                    if args[:2] == ["cache", "list"]:
                        assert args[args.index("--key") + 1] == os.environ["CACHE_KEY"]
                        assert args[args.index("--ref") + 1] == "refs/heads/main"
                        assert args[args.index("--jq") + 1] == ".[] | select(.key == env.CACHE_KEY) | .id"
                        print(os.environ["CACHE_IDS"], end="")
                        sys.exit(int(os.environ["LIST_STATUS"]))
                    assert args[:2] == ["cache", "delete"] and len(args) == 3
                    assert args[2].isdigit()
                    with Path(os.environ["DELETES"]).open("a") as out:
                        out.write(args[2] + "\\n")
                    sys.exit(int(os.environ["DELETE_STATUS"]))
                    '''))
                gh.chmod(0o755)
                deletes = root / "deletes"
                result = subprocess.run(["bash", "-c", script], env={
                    **os.environ, "PATH": str(root) + os.pathsep + os.environ["PATH"],
                    "CACHE_KEY": "setup-java-Linux-x64-gradle-test", "CACHE_IDS": ids,
                    "LIST_STATUS": str(list_status), "DELETE_STATUS": str(delete_status),
                    "DELETES": str(deletes),
                })
                self.assertEqual(result.returncode, expected_status)
                self.assertEqual(deletes.read_text().splitlines() if deletes.exists() else [], expected_deletes)


if __name__ == "__main__":
    unittest.main(verbosity=2)
