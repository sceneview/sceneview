"""Check published dependencies before Gradle resolves conflicts or selects variants."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

version = sys.argv[1]
repository = Path.home() / ".m2/repository/io/github/sceneview"
result = "com.github.kittinunf.result:result"
pins = {
    "org.jetbrains.kotlin:kotlin-stdlib": "2.2.20",
    "androidx.compose:compose-bom": "2026.06.01",
    "dev.romainguy:kotlin-math": "1.6.0",
    "androidx.core:core-ktx": "1.18.0",
    result: "3.0.1",
}
fuel = {"com.github.kittinunf.fuel:fuel", "com.github.kittinunf.fuel:fuel-coroutines"}
desktop = {"io.github.erkko68.filament:filament-compose-jvm"}
common = {"org.jetbrains.kotlin:kotlin-stdlib", "androidx.compose:compose-bom"}
required = {
    "sceneview": common | fuel | {"dev.romainguy:kotlin-math", result},
    "arsceneview": common | {"androidx.core:core-ktx"},
    "sceneview-compose": set(),
    "sceneview-compose-desktop": desktop,
}

ns = {"": "http://maven.apache.org/POM/4.0.0"}


def coordinate_of(element):
    return f"{element.findtext('groupId', namespaces=ns)}:{element.findtext('artifactId', namespaces=ns)}"


for module, coordinates in required.items():
    pom = repository / module / version / f"{module}-{version}.pom"
    root = ET.parse(pom).getroot()
    # Gradle publishes platform imports under dependencyManagement.
    dependencies = root.findall("dependencies/dependency", ns)
    dependencies += root.findall("dependencyManagement/dependencies/dependency", ns)
    found = set()
    for dep in dependencies:
        coordinate = coordinate_of(dep)
        if coordinate in fuel | {result} or coordinate.startswith("io.github.erkko68.filament:"):
            if coordinate not in coordinates or dep.findtext("scope", namespaces=ns) != "runtime":
                sys.exit(f"::error::Unexpected {coordinate} in {module} or incorrect runtime scope")
        if coordinate in fuel:
            exclusions = {coordinate_of(e) for e in dep.findall("exclusions/exclusion", ns)}
            if result not in exclusions:
                sys.exit(f"::error::{module} admits Result 3.1.0 via {coordinate}")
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
