// Maven Central, through the Central Portal API (https://central.sonatype.org/publish/publish-portal-api/).
//
//   central.mjs stage <zip> <name>   uploads the bundle, waits until Central accepts it, publishes nothing
//   central.mjs publish <id>         publishes a staged bundle; does nothing when it already is
//   central.mjs drop <id>            throws a staged bundle away
//
// Reads CENTRAL_USERNAME and CENTRAL_PASSWORD, the user token of the portal.
import { openAsBlob } from 'node:fs';
import { setTimeout as sleep } from 'node:timers/promises';
import { pathToFileURL } from 'node:url';
import { main, output, request } from './http.mjs';

const api = process.env.CENTRAL_URL ?? 'https://central.sonatype.com/api/v1/publisher';
const pause = Number(process.env.CENTRAL_PAUSE_MS ?? 15000);
const token = () => Buffer.from(`${process.env.CENTRAL_USERNAME}:${process.env.CENTRAL_PASSWORD}`).toString('base64');
const call = (path, options) => request(`${api}/${path}`, { ...options, headers: { Authorization: `Bearer ${token()}` } });
const status = async (id) => (await call(`status?id=${id}`, { method: 'POST' })).json();

async function until(id, wanted, minutes) {
  for (const end = Date.now() + minutes * 60_000; Date.now() < end; await sleep(pause)) {
    const { deploymentState: state, errors, purls } = await status(id);
    console.log(`${id}: ${state}`);
    if (wanted.includes(state)) return purls ?? [];
    if (state === 'FAILED') throw new Error(`Central refused the bundle: ${JSON.stringify(errors, null, 1)}`);
  }
  throw new Error(`${id} did not reach ${wanted.join(' or ')} in ${minutes} minutes`);
}

export async function stage(zip, name) {
  const form = new FormData();
  form.append('bundle', await openAsBlob(zip), 'bundle.zip');
  const query = new URLSearchParams({ name, publishingType: 'USER_MANAGED' });
  const id = (await (await call(`upload?${query}`, { method: 'POST', body: form, retry: false })).text()).trim();
  output('deployment', id);
  await until(id, ['VALIDATED'], 30);
}

export async function publish(id) {
  // Publishing takes minutes at Central: a run that starts again finds the state the last one left.
  if ((await status(id)).deploymentState === 'VALIDATED') await call(`deployment/${id}`, { method: 'POST', retry: false });
  const published = await until(id, ['PUBLISHED'], 60);
  output('purls', JSON.stringify(published));
}

export async function drop(id) {
  await call(`deployment/${id}`, { method: 'DELETE' });
  console.log(`${id} dropped, nothing was published.`);
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await main({ stage, publish, drop });
