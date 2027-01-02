import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { test } from 'node:test';

const modules = ['sceneview', 'arsceneview', 'sceneview-core', 'sceneview-compose'];
const published = modules.map(name => `pkg:maven/io.github.sceneview/${name}@test`);

// No network or sleeping. A zero-minute check still gets one attempt per file.
function served(answers, mode = '', purls = [], retry = false) {
  const { status, stdout, stderr, error } = spawnSync('bash', ['-c', `
    SECONDS=0
    sleep() { SECONDS=$((SECONDS+60)); }
    curl() {
      local url="\${!#}"
      echo "$url" >&2
      if (( SECONDS >= 60 )) && [[ "$url" != *googleapis.com* ]]; then echo 429; return; fi
      case "$url" in
        ${Object.entries(answers).map(([pattern, code]) => `*${pattern}*) echo ${code} ;;`).join('\n')}
        *) echo 200 ;;
      esac
    }
    GITHUB_OUTPUT=$(mktemp)
    trap 'rm -f "$GITHUB_OUTPUT"' EXIT
    source served.sh test "$2" "$1"
    cat "$GITHUB_OUTPUT"
  `, 'test', mode, retry ? '1' : '0'], {
    cwd: import.meta.dirname, encoding: 'utf8', timeout: 5000,
    env: { PATH: process.env.PATH, PUBLISHED_PURLS: JSON.stringify(purls) },
  });
  assert.ifError(error);
  return { status, log: stdout, calls: stderr.trim().split('\n') };
}

test('a throttled Central endpoint does not stop the remaining checks', () => {
  const result = served({ 'repo1.maven.org': 429 }, 'release');
  assert.equal(result.status, 0, result.log);
  for (const name of modules) {
    assert.ok(result.calls.includes(`https://repo.maven.apache.org/maven2/io/github/sceneview/${name}/test/${name}-test.pom`));
  }
  assert.equal(result.calls.at(-1), 'https://github.com/sceneview/sceneview/releases/tag/vtest');
});

test('a published coordinate can confirm that exact POM when all downloads are throttled', () => {
  const result = served({ '.pom': 429 }, '', published);
  assert.equal(result.status, 0, result.log);
  assert.match(result.log, /::warning::.*429/);
  for (const other of [[], [...published.slice(0, -1), published.at(-1) + '-other']]) {
    assert.equal(served({ '.pom': 429 }, '', other).status, 1);
  }
});

test('a docs run without publisher data can still verify the files on a Central mirror', () => {
  const result = served({ 'repo1.maven.org': 429, 'repo.maven.apache.org': 429 }, 'release');
  assert.equal(result.status, 0, result.log);
  assert.equal(result.calls.filter(url => url.includes('maven-central.storage-download.googleapis.com')).length, 4);
});

test('a later 200 on the mirror can verify a file after an initial propagation delay', () => {
  const result = served({ 'repo1.maven.org': 404 }, '', published, true);
  assert.equal(result.status, 0, result.log);
  assert.ok(result.calls.some(url => url.includes('googleapis.com')));
});

test('a missing file or server error still fails even after publication', () => {
  for (const code of [404, 503]) {
    const result = served({ 'sceneview-core-test.pom': code }, '', published);
    assert.equal(result.status, 1);
    assert.match(result.log, /::error::.*sceneview-core-test.pom/);
  }
  assert.equal(served({ 'repo1.maven.org': 429, 'arsceneview-test.pom': 404 }, '', published).status, 1);
  assert.equal(served({ '.pom': 404 }, '', published, true).status, 1, '429 on retry after a 404');
  assert.equal(served({ 'github.com': 404 }, 'release', published).status, 1);
});

test('preparation checks the second Central endpoint before deciding to publish', () => {
  for (const [answer, state] of [[200, 'published'], [404, 'new']]) {
    const result = served({ 'repo1.maven.org': 429, 'repo.maven.apache.org': answer }, 'prepare');
    assert.equal(result.status, 0, result.log);
    assert.ok(result.log.includes(`maven=${state}`));
    assert.equal(result.calls.length, 2);
  }
  assert.equal(served({ '.pom': 429 }, 'prepare').status, 1);
});

test('a mirror can confirm an existing release but cannot authorize a new one', () => {
  const throttled = { 'repo1.maven.org': 429, 'repo.maven.apache.org': 429 };
  assert.match(served(throttled, 'prepare').log, /maven=published/);
  const missing = served({ ...throttled, 'googleapis.com': 404 }, 'prepare');
  assert.equal(missing.status, 1);
  assert.doesNotMatch(missing.log, /maven=new/);
});
