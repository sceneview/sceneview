// npm, by Trusted Publishing: npm trusts release.yml of this repository, there is no token to store.
//
//   npm-publish.mjs try <file.tgz>...       npm would accept each package from this workflow; publishes nothing
//   npm-publish.mjs publish <file.tgz>...   publishes each package, skips one that is already there
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { setTimeout as sleep } from 'node:timers/promises';
import { main, request } from './http.mjs';

const registry = process.env.NPM_URL ?? 'https://registry.npmjs.org';
const pause = Number(process.env.NPM_PAUSE_MS ?? 20_000);
// The full path: npm takes `npm/file.tgz` for a repository of GitHub.
const npmPublish = (file, ...options) => execFileSync('npm', ['publish', ...options, '--access', 'public', resolve(file)], { stdio: 'inherit' });

function manifest(file) {
  return JSON.parse(execFileSync('tar', ['-xzOf', file, 'package/package.json'], { encoding: 'utf8' }));
}

// True or false; undefined during an outage, when npm does not say.
async function published({ name, version }, file) {
  let status, found;
  try {
    const response = await fetch(`${registry}/${name}/${version}`, { signal: AbortSignal.timeout(20_000) });
    status = response.status;
    if (response.ok) found = await response.json();
  } catch (error) {
    status = String(error.cause ?? error);
  }
  if (found) {
    // The same number on another file would leave this release out without a word.
    const ours = `sha512-${createHash('sha512').update(readFileSync(file)).digest('base64')}`;
    if (found.dist.integrity !== ours) throw new Error(`npm already has another file as ${name} ${version}: take the next version`);
    return true;
  }
  if (status === 404) return false;
  if (status >= 400 && status < 500 && status !== 429) throw new Error(`npm answered ${status} for ${name} ${version}`);
  console.log(`npm answered ${status} for ${name} ${version}.`);
}

// Before a publication, no answer is not a "no".
async function alreadyThere(pkg, file) {
  for (let i = 1; i <= 5; i++) {
    const there = await published(pkg, file);
    if (there !== undefined) return there;
    await sleep(pause);
  }
  throw new Error(`npm does not say whether it has ${pkg.name} ${pkg.version}`);
}

async function trusted({ name }) {
  const ask = `${process.env.ACTIONS_ID_TOKEN_REQUEST_URL}&audience=npm:registry.npmjs.org`;
  const identity = await (await request(ask, { headers: { Authorization: `Bearer ${process.env.ACTIONS_ID_TOKEN_REQUEST_TOKEN}` } })).json();
  // npm trades the identity of this run for a short token. Getting one is the proof; it is not used.
  await request(`${registry}/-/npm/v1/oidc/token/exchange/package/${name}`, { method: 'POST', headers: { Authorization: `Bearer ${identity.value}` } });
}

async function attempt(...files) {
  for (const file of files) {
    const pkg = manifest(file);
    if (await alreadyThere(pkg, file)) {
      console.log(`${pkg.name} ${pkg.version} is already on npm.`);
      continue;
    }
    await trusted(pkg);
    npmPublish(file, '--dry-run');
    console.log(`npm accepts ${pkg.name} ${pkg.version} from this workflow. Nothing was published.`);
  }
}

async function publish(...files) {
  for (const file of files) {
    const pkg = manifest(file);
    if (await alreadyThere(pkg, file)) {
      console.log(`${pkg.name} ${pkg.version} is already on npm.`);
      continue;
    }
    npmPublish(file);
    for (let i = 0; !(await published(pkg, file)); i++) {
      if (i === 30) throw new Error(`${pkg.name} ${pkg.version} is not on npm ten minutes after its publication`);
      await sleep(pause);
    }
    console.log(`${pkg.name} ${pkg.version} is on npm.`);
  }
}

await main({ try: attempt, publish });
