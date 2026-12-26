"""Check published dependencies before Gradle resolves conflicts or selects variants, and that the
Android libraries carry llms.txt.

check-poms.py <version> [<Maven repository folder>, default ~/.m2/repository]
"""

import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

version = sys.argv[1]
root = Path(sys.argv[2]) if len(sys.argv) > 2 else Path.home() / ".m2/repository"
repository = root / "io/github/sceneview"
pins = {
    "org.jetbrains.kotlin:kotlin-stdlib": "2.2.20",
    "androidx.compose:compose-bom": "2026.06.01",
    "dev.romainguy:kotlin-math": "1.6.0",
    "androidx.core:core-ktx": "1.18.0",
}
desktop = {"io.github.erkko68.filament:filament-compose-jvm"}
common = {"org.jetbrains.kotlin:kotlin-stdlib", "androidx.compose:compose-bom"}
required = {
    "sceneview": common | {"dev.romainguy:kotlin-math"},
    "arsceneview": common | {"androidx.core:core-ktx"},
    "sceneview-compose": set(),
    "sceneview-compose-desktop": desktop,
}

ns = {"": "http://maven.apache.org/POM/4.0.0"}


def coordinate_of(element):
    return f"{element.findtext('groupId', namespaces=ns)}:{element.findtext('artifactId', namespaces=ns)}"


for module, coordinates in required.items():
    pom = repository / module / version / f"{module}-{version}.pom"
    project = ET.parse(pom).getroot()
    # Gradle publishes platform imports under dependencyManagement.
    dependencies = project.findall("dependencies/dependency", ns)
    dependencies += project.findall("dependencyManagement/dependencies/dependency", ns)
    found = set()
    for dep in dependencies:
        coordinate = coordinate_of(dep)
        if coordinate.startswith(("com.github.kittinunf.", "com.github.kittinunf:")):
            sys.exit(f"::error::Unexpected {coordinate} in {module} (#5815)")
        if coordinate.startswith("io.github.erkko68.filament:"):
            if coordinate not in coordinates or dep.findtext("scope", namespaces=ns) != "runtime":
                sys.exit(f"::error::Unexpected {coordinate} in {module} or incorrect runtime scope")
        found.add(coordinate)
        # Compose desktop uses its own Kotlin and math versions.
        if module.startswith("sceneview-compose") or coordinate not in pins:
            continue
        actual = dep.findtext("version", namespaces=ns)
        if actual != pins[coordinate]:
            sys.exit(f"::error::{module} declares {coordinate}:{actual}, expected {pins[coordinate]}")
        print(f"{module} declares {coordinate}:{actual}")
    missing = coordinates - found
    if missing:
        sys.exit(f"::error::{pom} lacks {', '.join(sorted(missing))}")

for module in ("sceneview", "arsceneview"):
    for name in (f"{module}-{version}.aar", f"{module}-{version}-sources.jar"):
        with zipfile.ZipFile(repository / module / version / name) as archive:
            if "llms.txt" not in archive.namelist():
                sys.exit(f"::error::{name} lacks llms.txt")
        print(f"{name} carries llms.txt")
