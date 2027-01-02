// central.mjs, play.mjs and npm-publish.mjs against a local server that answers as Central, Google and npm do.
import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { createHash, generateKeyPairSync } from 'node:crypto';
import { chmodSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';

const here = import.meta.dirname;
const dir = mkdtempSync(join(tmpdir(), 'publish-'));
writeFileSync(join(dir, 'bundle'), 'bytes');
writeFileSync(join(dir, 'whatsnew-en-US'), 'Faster.\n');
const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' } });

async function run(script, args, answer) {
  const calls = [];
  const server = createServer(async (req, res) => {
    let body = '';
    for await (const chunk of req) body += chunk;
    calls.push(`${req.method} ${req.url}`);
    const [status, reply] = answer(`${req.method} ${req.url}`, body);
    res.writeHead(status).end(typeof reply === 'string' ? reply : JSON.stringify(reply));
  }).listen(0);
  const url = `http://localhost:${server.address().port}`;
  const child = spawn(process.execPath, [join(here, script), ...args], { env: {
    PATH: `${dir}/bin:${process.env.PATH}`, NPM_PAUSE_MS: '1', CENTRAL_URL: url, CENTRAL_PAUSE_MS: '1', CENTRAL_USERNAME: 'user', CENTRAL_PASSWORD: 'hunter2', PLAY_URL: url, NPM_URL: url,
    PLAY_SERVICE_ACCOUNT: JSON.stringify({ client_email: 'a@b', private_key: privateKey, token_uri: `${url}/token` }),
  } });
  let log = '';
  for (const stream of [child.stdout, child.stderr]) stream.on('data', (data) => { log += data; });
  const code = await new Promise((resolve) => child.on('close', resolve));
  server.close();
  assert.doesNotMatch(log, /hunter2|aHVudGVyMg|PRIVATE KEY|secret-token/, 'a credential reached the log');
  return { code, log, calls };
}

test('stage waits until Central accepts the bundle and publishes nothing', async () => {
  const states = ['PENDING', 'VALIDATING', 'VALIDATED'];
  const { code, log, calls } = await run('central.mjs', ['stage', join(dir, 'bundle'), 'x'], (call) =>
    call.includes('/upload?') ? [201, 'id-1'] : [200, { deploymentState: states.shift() }]);
  assert.equal(code, 0, log);
  assert.match(calls[0], /publishingType=USER_MANAGED/);
  assert.match(log, /deployment=id-1/);
  assert.ok(!calls.some((call) => call.includes('/deployment/')));
});

test('stage reports why Central refused the bundle', async () => {
  const { code, log } = await run('central.mjs', ['stage', join(dir, 'bundle'), 'x'], (call) =>
    call.includes('/upload?') ? [201, 'id-1'] : [200, { deploymentState: 'FAILED', errors: { pom: ['no licence'] } }]);
  assert.equal(code, 1);
  assert.match(log, /no licence/);
});

for (const [first, posts] of [['VALIDATED', 1], ['PUBLISHING', 0], ['PUBLISHED', 0]]) {
  test(`publish starting from ${first} asks ${posts} time(s)`, async () => {
    const states = [first, 'PUBLISHING', 'PUBLISHED'];
    const purls = ['pkg:maven/io.github.sceneview/sceneview@test'];
    const { code, log, calls } = await run('central.mjs', ['publish', 'id-1'], (call) =>
      call.startsWith('POST /deployment/') ? [204, ''] : [200, { deploymentState: states.shift() ?? 'PUBLISHED', purls }]);
    assert.equal(code, 0, log);
    assert.ok(log.includes(`purls=${JSON.stringify(purls)}`), log);
    assert.equal(calls.filter((call) => call === 'POST /deployment/id-1').length, posts);
  });
}

function google({ live = [], bundles = [], validate = 200 } = {}) {
  const sent = {};
  return [sent, (call, body) => {
    if (call === 'POST /token') return [200, { access_token: 'secret-token' }];
    if (call.endsWith('/edits')) return [200, { id: 'e1' }];
    if (call.startsWith('POST /upload/')) return [200, { versionCode: 7 }];
    if (call.endsWith('/bundles')) return [200, { bundles }];
    if (call.startsWith('GET ')) return [200, { releases: live }];
    if (call.startsWith('PUT ')) { sent.track = JSON.parse(body); return [200, {}]; }
    if (call.endsWith(':validate')) return [validate, validate === 200 ? {} : 'bad notes'];
    if (call.startsWith('DELETE ')) return [204, ''];
    return [200, {}];
  }];
}
const args = ['production', join(dir, 'bundle'), '4.84.0', '7', dir];

test('try goes to validation, commits nothing and deletes its edit', async () => {
  const [sent, answer] = google();
  const { code, log, calls } = await run('play.mjs', ['try', ...args], answer);
  assert.equal(code, 0, log);
  assert.ok(!calls.some((call) => call.endsWith(':commit')));
  assert.match(calls.at(-1), /^DELETE .*\/edits\/e1$/);
  assert.deepEqual(sent.track.releases, [{ name: '4.84.0', versionCodes: ['7'], status: 'completed', inAppUpdatePriority: 3, releaseNotes: [{ language: 'en-US', text: 'Faster.' }] }]);
});

test('publish commits once, after validation', async () => {
  const { code, log, calls } = await run('play.mjs', ['publish', ...args], google()[1]);
  assert.equal(code, 0, log);
  assert.deepEqual(calls.slice(-2).map((call) => call.split(':').at(-1)), ['validate', 'commit']);
});

test('publish does nothing for a version that is already out', async () => {
  const { code, calls } = await run('play.mjs', ['publish', ...args], google({ live: [{ name: '4.84.0', status: 'completed' }] })[1]);
  assert.equal(code, 0);
  assert.ok(!calls.some((call) => /upload|commit/.test(call)));
});

test('publish does not commit what Play refuses', async () => {
  const { code, log, calls } = await run('play.mjs', ['publish', ...args], google({ validate: 400 })[1]);
  assert.equal(code, 1);
  assert.match(log, /bad notes/);
  assert.ok(!calls.some((call) => call.endsWith(':commit')));
});

const tgz = join(dir, 'pkg.tgz');
mkdirSync(join(dir, 'package'));
writeFileSync(join(dir, 'package', 'package.json'), JSON.stringify({ name: 'pkg', version: '1.2.3' }));
execFileSync('tar', ['-czf', tgz, '-C', dir, 'package']);
mkdirSync(join(dir, 'bin'));
writeFileSync(join(dir, 'bin', 'npm'), '#!/bin/sh\necho "npm $1 ran"\n');
chmodSync(join(dir, 'bin', 'npm'), 0o755);
const integrity = `sha512-${createHash('sha512').update(readFileSync(tgz)).digest('base64')}`;
const there = [200, { dist: { integrity } }], missing = [404, ''], outage = [503, ''];

test('npm: a package that is already there, from the same file, is left alone', async () => {
  const { code, log, calls } = await run('npm-publish.mjs', ['publish', tgz], () => there);
  assert.equal(code, 0, log);
  assert.deepEqual(calls, ['GET /pkg/1.2.3']);
});

test('npm: the same version from another file stops the release', async () => {
  const { code, log } = await run('npm-publish.mjs', ['publish', tgz], () => [200, { dist: { integrity: 'sha512-other' } }]);
  assert.equal(code, 1);
  assert.match(log, /another file as pkg 1\.2\.3/);
});

test('npm: an outage before and after the publication does not stop it', async () => {
  const answers = [outage, missing, outage, missing, outage, there];
  const { code, log } = await run('npm-publish.mjs', ['publish', tgz], () => answers.shift());
  assert.equal(code, 0, log);
  assert.equal(log.match(/npm publish ran/g).length, 1);
  assert.equal(answers.length, 0);
});

for (const [name, answer] of [['an outage that lasts', outage], ['a refusal', [403, '']]]) {
  test(`npm: ${name} is not a version that is missing`, async () => {
    const { code, log } = await run('npm-publish.mjs', ['publish', tgz], () => answer);
    assert.equal(code, 1);
    assert.doesNotMatch(log, /npm publish ran/);
  });
}
