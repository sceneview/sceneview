// Prints the version of sceneview-mcp that goes out with SceneView <X.Y.Z>, and writes it in the files
// that carry it: the one of mcp/package.json when npm does not have it yet, else the next one.
//
//   mcp-version.mjs <X.Y.Z> [<version of sceneview-mcp, unless the files have a later one>]
import { execFileSync } from 'node:child_process';
import { readFileSync, writeFileSync } from 'node:fs';

const files = ['mcp/package.json', 'mcp/package-lock.json', 'mcp/manifest.json', 'mcp/server.json', 'gemini-extension.json', 'mcp/src/generated/version.ts'];
const current = JSON.parse(readFileSync('mcp/package.json', 'utf8')).version;
const [, , sdk, exact] = process.argv;
const later = (a, b) => a.localeCompare(b, 'en', { numeric: true }) > 0;
let next = exact && later(exact, current) ? exact : current;
if (!exact) {
  const response = await fetch('https://registry.npmjs.org/sceneview-mcp', { headers: { Accept: 'application/vnd.npm.install-v1+json' } });
  if (!response.ok) throw new Error(`npm answered ${response.status}`);
  if ((await response.json()).versions[current]) {
    const [major, minor, patch] = current.split('.').map(Number);
    next = sdk.endsWith('.0') ? `${major}.${minor + 1}.0` : `${major}.${minor}.${patch + 1}`;
  }
}
if (next !== current) {
  for (const file of files) {
    const text = readFileSync(file, 'utf8');
    // The lock file also names other packages: only the two lines about this one, at the top, change.
    const [head, tail] = file.endsWith('lock.json') ? [text.slice(0, 400), text.slice(400)] : [text, ''];
    if (!head.includes(`"${current}"`)) throw new Error(`${file} does not say ${current}`);
    writeFileSync(file, head.replaceAll(`"${current}"`, `"${next}"`) + tail);
  }
}
process.stderr.write(execFileSync('git', ['diff', '--stat', '--', ...files]));
console.log(next);
