// Google Play, through the Play Developer API (https://developers.google.com/android-publisher).
//
//   play.mjs try <track> <aab> <name> <code> <notes folder>       everything but the commit
//   play.mjs publish <track> <aab> <name> <code> <notes folder>   to 100 % of the track
//
// <notes folder> holds one whatsnew-<locale> file per language (play_store_notes.py writes it).
// Reads PLAY_SERVICE_ACCOUNT, the JSON key of the service account.
import { createSign } from 'node:crypto';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { main, request } from './http.mjs';

const host = process.env.PLAY_URL ?? 'https://androidpublisher.googleapis.com';
const app = 'androidpublisher/v3/applications/io.github.sceneview.demo/edits';

async function accessToken() {
  const key = JSON.parse(process.env.PLAY_SERVICE_ACCOUNT);
  const now = Math.floor(Date.now() / 1000);
  const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
  const scope = 'https://www.googleapis.com/auth/androidpublisher';
  const claim = { iss: key.client_email, scope, aud: key.token_uri, iat: now, exp: now + 3600 };
  const unsigned = `${encode({ alg: 'RS256', typ: 'JWT' })}.${encode(claim)}`;
  const assertion = `${unsigned}.${createSign('RSA-SHA256').update(unsigned).sign(key.private_key, 'base64url')}`;
  const body = new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion });
  return (await (await request(key.token_uri, { method: 'POST', body })).json()).access_token;
}

export function releaseNotes(folder) {
  if (!existsSync(folder)) return [];
  return readdirSync(folder).filter((file) => file.startsWith('whatsnew-')).sort().map((file) => (
    { language: file.slice('whatsnew-'.length), text: readFileSync(join(folder, file), 'utf8').trim() }));
}

async function release(commit, track, aab, name, code, notes) {
  const authorization = { Authorization: `Bearer ${await accessToken()}` };
  const call = async (method, path, body, options) => {
    const headers = { ...authorization, 'Content-Type': 'application/json' };
    const response = await request(`${host}/${path}`, { method, headers, body: body && JSON.stringify(body), ...options });
    return response.status === 204 ? {} : response.json();
  };
  const edit = `${app}/${(await call('POST', app, {}, { retry: false })).id}`;
  try {
    const live = (await call('GET', `${edit}/tracks/${track}`)).releases ?? [];
    if (live.some((r) => r.status === 'completed' && r.name === name)) {
      console.log(`${name} is already at 100 % of ${track}.`);
      return;
    }
    const uploaded = (await call('GET', `${edit}/bundles`)).bundles ?? [];
    if (!uploaded.some((bundle) => bundle.versionCode === Number(code))) {
      const body = readFileSync(aab);
      const headers = { ...authorization, 'Content-Type': 'application/octet-stream' };
      const bundle = await call('POST', `upload/${edit}/bundles?uploadType=media`, null, { headers, body, retry: false });
      if (bundle.versionCode !== Number(code)) throw new Error(`the bundle holds version code ${bundle.versionCode}, not ${code}`);
    }
    // Priority 3 of 5: the demo offers the update inside the app.
    const releases = [{ name, versionCodes: [code], status: 'completed', inAppUpdatePriority: 3, releaseNotes: releaseNotes(notes) }];
    await call('PUT', `${edit}/tracks/${track}`, { track, releases });
    await call('POST', `${edit}:validate`);
    if (commit) {
      await call('POST', `${edit}:commit`, null, { retry: false });
      console.log(`${name} (${code}) is at 100 % of ${track}.`);
      return;
    }
    console.log(`Play accepts ${name} (${code}) on ${track}. Nothing was committed.`);
  } catch (error) {
    commit = false;
    throw error;
  } finally {
    // An edit left open blocks nobody, but the next one starts cleaner without it.
    if (!commit) await call('DELETE', edit).catch(() => {});
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  await main({ try: (...args) => release(false, ...args), publish: (...args) => release(true, ...args) });
}
