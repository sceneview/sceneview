#!/usr/bin/env python3
"""Resolve static-site release placeholders from the canonical Gradle property."""
import argparse
import json
from pathlib import Path
import re


def prepare(source, properties, deprecation=Path(__file__).resolve().parents[1] / "DEPRECATION.md"):
    matches = re.findall(r'^VERSION_NAME\s*=\s*(\S+)\s*$', properties.read_text(), re.M)
    if len(matches) != 1 or not re.fullmatch(r'\d+\.\d+\.\d+(?:[-+][\w.-]+)?', matches[0]):
        raise ValueError('Expected one valid VERSION_NAME in gradle.properties')
    version = matches[0]
    policy = deprecation.read_text()
    sdk_eol = re.search(r'^\| `SceneViewSwift`[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    demo_eol = re.search(r'^\| SceneView Demo for iOS[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    if not sdk_eol or not demo_eol:
        raise ValueError('Missing canonical package/demo retirement versions in DEPRECATION.md')
    replacements = {'{{SCENEVIEW_VERSION}}': version,
                    '{{SCENEVIEW_EOL_VERSION}}': sdk_eol[1],
                    '{{SCENEVIEW_APPLE_DEMO_VERSION}}': demo_eol[1]}
    for path in source.rglob('*.html'):
        text = path.read_text()
        for token, value in replacements.items():
            text = text.replace(token, value)
        path.write_text(text)
    (source / 'version.json').write_text(json.dumps({'version': version}) + '\n')
    print(f'Static website version: {version}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=Path('website-static'))
    parser.add_argument('--properties', type=Path, default=Path('gradle.properties'))
    parser.add_argument("--deprecation", type=Path, default=Path(__file__).resolve().parents[1] / "DEPRECATION.md")
    args = parser.parse_args()
    prepare(args.source, args.properties, args.deprecation)
