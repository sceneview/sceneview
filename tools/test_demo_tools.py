"""Run the demo scripts offline, without a device."""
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


if __name__ == "__main__":
    unittest.main()
