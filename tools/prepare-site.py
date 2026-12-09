#!/usr/bin/env python3
"""Resolve release placeholders and GitHub stars before the static site deploys."""
import argparse
import json
import os
from pathlib import Path
import re
from urllib.request import Request, urlopen


def github_stars():
    """Resolve once per build; credentials never enter the generated HTML."""
    raw = os.environ.get('GITHUB_STARS')
    if raw is None:
        headers = {'Accept': 'application/vnd.github+json', 'User-Agent': 'sceneview-site-build'}
        if os.environ.get('GITHUB_TOKEN'):
            headers['Authorization'] = 'Bearer ' + os.environ['GITHUB_TOKEN']
        try:
            request = Request('https://api.github.com/repos/sceneview/sceneview', headers=headers)
            with urlopen(request, timeout=10) as response:
                raw = json.load(response).get('stargazers_count')
        except Exception:
            return ''
    try:
        count = int(raw)
        if count <= 0:
            return ''
        if count < 1000:
            return str(count)
        return f'{count / 1000:.1f}'.removesuffix('.0') + 'k'
    except (ValueError, TypeError, OverflowError):
        return ''


def prepare(source, properties, deprecation=Path(__file__).resolve().parents[1] / "DEPRECATION.md", versions_toml=Path(__file__).resolve().parents[1] / "gradle/libs.versions.toml"):
    matches = re.findall(r'^VERSION_NAME\s*=\s*(\S+)\s*$', properties.read_text(), re.M)
    if len(matches) != 1 or not re.fullmatch(r'\d+\.\d+\.\d+(?:[-+][\w.-]+)?', matches[0]):
        raise ValueError('Expected one valid VERSION_NAME in gradle.properties')
    version = matches[0]
    policy = deprecation.read_text()
    sdk_eol = re.search(r'^\| `SceneViewSwift`[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    demo_eol = re.search(r'^\| SceneView Demo for iOS[^\n]*?\| (\d+\.\d+\.\d+) \|', policy, re.M)
    if not sdk_eol or not demo_eol:
        raise ValueError('Missing canonical package/demo retirement versions in DEPRECATION.md')
    filament_web = re.search(r'^filamentWeb\s*=\s*"(\d+\.\d+\.\d+(?:[-+][\w.-]+)?)"\s*$', versions_toml.read_text(), re.M)
    if not filament_web:
        raise ValueError('Missing canonical filamentWeb version in gradle/libs.versions.toml')
    replacements = {'{{GITHUB_STARS}}': github_stars(),
                    '{{SCENEVIEW_VERSION}}': version,
                    '{{SCENEVIEW_EOL_VERSION}}': sdk_eol[1],
                    '{{SCENEVIEW_APPLE_DEMO_VERSION}}': demo_eol[1],
                    '{{FILAMENT_WEB_VERSION}}': filament_web[1]}
    for path in source.rglob('*.html'):
        text = path.read_text()
        for token, value in replacements.items():
            text = text.replace(token, value)
        text = re.sub(r'<span\b[^>]*\bdata-github-stars[^>]*>\s*</span>', '', text)
        path.write_text(text)
    (source / 'version.json').write_text(json.dumps({'version': version}) + '\n')
    print(f'Static website version: {version}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=Path('website-static'))
    parser.add_argument('--properties', type=Path, default=Path('gradle.properties'))
    parser.add_argument("--deprecation", type=Path, default=Path(__file__).resolve().parents[1] / "DEPRECATION.md")
    parser.add_argument("--versions-toml", type=Path, default=Path(__file__).resolve().parents[1] / "gradle/libs.versions.toml")
    args = parser.parse_args()
    prepare(args.source, args.properties, args.deprecation, args.versions_toml)
