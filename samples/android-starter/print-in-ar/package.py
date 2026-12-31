"""Package only the public starter, sample sources and SceneView tray for Android Studio."""
from pathlib import Path
from html import unescape
import re
import sys
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SAMPLE = Path(__file__).resolve().parent
ROOT = SAMPLE.parents[2]
STARTER = SAMPLE.parent / "standalone"
PAGE = ROOT / "website-static/claude-3d-builds"
PACKAGE = "java/io/github/sceneview/sample/print"


def package(output):
    # A change to this sample alone runs the consumer check but not the site check.
    screen = (SAMPLE / "PrintInRoom.kt").read_text().split("\n", 1)[1].strip()
    if f"<code>{screen}</code>" not in unescape((PAGE / "index.html").read_text()):
        raise ValueError("Update the copyable PrintInRoom.kt on /claude-3d-builds/#android")

    # Use the same Android project and dependency versions as the standalone starter check.
    floor = dict(re.findall(r"^([a-z]+)=(.+)$", (ROOT / "tools/consumer-floor/gradle.properties").read_text(), re.M))
    version = re.search(r"^VERSION_NAME=(.+)$", (ROOT / "gradle.properties").read_text(), re.M)[1]
    properties = (STARTER / "gradle.properties").read_text().rstrip()
    properties += f"\nsv={version}\nbom={floor['bom']}\nactivity={floor['activity']}\n"
    files = {
        "LICENSE": ROOT / "LICENSE",
        "NOTICE": ROOT / "NOTICE",
        "README.md": SAMPLE / "README.md",
        "settings.gradle.kts": STARTER / "settings.gradle.kts",
        "build.gradle.kts": STARTER / "build.gradle.kts",
        "gradle.properties": properties.encode(),
        "gradlew": ROOT / "gradlew",
        "gradlew.bat": ROOT / "gradlew.bat",
        "gradle/wrapper/gradle-wrapper.jar": ROOT / "gradle/wrapper/gradle-wrapper.jar",
        "gradle/wrapper/gradle-wrapper.properties": ROOT / "gradle/wrapper/gradle-wrapper.properties",
        "app/build.gradle.kts": SAMPLE / "build.gradle.kts",
        "app/src/main/AndroidManifest.xml": SAMPLE / "AndroidManifest.xml",
        f"app/src/main/{PACKAGE}/MainActivity.kt": SAMPLE / "MainActivity.kt",
        f"app/src/main/{PACKAGE}/PrintInRoom.kt": SAMPLE / "PrintInRoom.kt",
        f"app/src/test/{PACKAGE}/TrayTest.java": SAMPLE / "TrayTest.java",
        "app/src/main/assets/desk-tray.3mf": PAGE / "desk-tray.3mf",
        "app/src/main/res/drawable-nodpi/tray.webp": PAGE / "tray-dark.webp",
    }
    with ZipFile(output, "w") as archive:
        for name, source in files.items():
            entry = ZipInfo(f"PrintInAR/{name}")
            entry.create_system = 3
            entry.external_attr = (0o100755 if name == "gradlew" else 0o100644) << 16
            archive.writestr(entry, source.read_bytes() if isinstance(source, Path) else source, ZIP_DEFLATED)


if __name__ == "__main__":
    package(sys.argv[1])
