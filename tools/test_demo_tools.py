"""Run the demo scripts offline, without a device or an installed Maestro."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


class DemoToolsTest(unittest.TestCase):
    def test_cold_start_only_uses_activity_manager(self):
        with tempfile.TemporaryDirectory() as sdk:
            adb = Path(sdk, "platform-tools/adb")
            adb.parent.mkdir()
            adb.write_text("""#!/bin/bash
case "$*" in
    *"am start -W"*) printf 'LaunchState: COLD\\nTotalTime: 320\\nWaitTime: 330\\n' ;;
    *"am force-stop"*) ;;
    *) echo "Unexpected command: $*" >&2; exit 1 ;;
esac
""")
            adb.chmod(0o755)
            out = subprocess.check_output(
                ["bash", "-c", "sleep() { :; }; source tools/measure-demo-cold-start.sh 1 fake"],
                cwd=ROOT, env=dict(os.environ, ANDROID_HOME=sdk), text=True,
            )
            self.assertEqual(out.splitlines()[1], "1\tCOLD\t320\t330")
            self.assertIn("median=320ms", out)
            self.assertIn("p90=330ms", out)

    def test_maestro_installer_receives_the_pin_locally_and_in_ci(self):
        workflow = (ROOT / ".github/workflows/device-qa.yml").read_text()
        installs = [line for line in workflow.splitlines() if 'curl ' in line and 'get.maestro.' in line]
        self.assertEqual(len(installs), 2)
        for command in ["maestro_ensure", *installs]:
            with self.subTest(command=command), tempfile.TemporaryDirectory() as home:
                subprocess.run(["bash", "-ec", """
                    source .claude/scripts/lib/maestro.sh
                    export EXPECTED="$MAESTRO_VERSION"
                    curl() {
                        echo 'test "$MAESTRO_VERSION" = "$EXPECTED" || exit 1'
                        echo 'mkdir -p "$HOME/.maestro/bin"; touch "$HOME/.maestro/bin/maestro"; chmod +x "$HOME/.maestro/bin/maestro"'
                    }
                """ + command], cwd=ROOT, env={"HOME": home, "PATH": "/usr/bin:/bin"}, check=True)
