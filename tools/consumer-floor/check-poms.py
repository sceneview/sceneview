"""Check the versions declared by the two Android publications before Gradle resolves conflicts."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

version = sys.argv[1]
repository = Path.home() / ".m2/repository/io/github/sceneview"
pins = {
    "org.jetbrains.kotlin:kotlin-stdlib": "2.2.20",
    "androidx.compose:compose-bom": "2026.06.01",
    "dev.romainguy:kotlin-math": "1.6.0",
    "androidx.core:core-ktx": "1.18.0",
}
common = {"org.jetbrains.kotlin:kotlin-stdlib", "androidx.compose:compose-bom"}
required = {
    "sceneview": common | {"dev.romainguy:kotlin-math"},
    "arsceneview": common | {"androidx.core:core-ktx"},
}

for module, coordinates in required.items():
    pom = repository / module / version / f"{module}-{version}.pom"
    root = ET.parse(pom).getroot()
    # Gradle publishes platform imports under dependencyManagement.
    ns = {"": "http://maven.apache.org/POM/4.0.0"}
    dependencies = root.findall("dependencies/dependency", ns)
    dependencies += root.findall("dependencyManagement/dependencies/dependency", ns)
    found = set()
    for dep in dependencies:
        coordinate = f"{dep.findtext('groupId', namespaces=ns)}:{dep.findtext('artifactId', namespaces=ns)}"
        if coordinate not in pins:
            continue
        actual = dep.findtext("version", namespaces=ns)
        if actual != pins[coordinate]:
            sys.exit(f"::error::{module} declares {coordinate}:{actual}, expected {pins[coordinate]}")
        found.add(coordinate)
        print(f"{module} declares {coordinate}:{actual}")
    missing = coordinates - found
    if missing:
        sys.exit(f"::error::{pom} lacks {', '.join(sorted(missing))}")
