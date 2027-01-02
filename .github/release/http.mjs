// fetch with a readable error and, for requests that are safe to repeat, retries.
import { appendFileSync } from 'node:fs';
import { setTimeout as sleep } from 'node:timers/promises';

export async function request(url, { retry = true, wait = 5000, ...options } = {}) {
  for (let attempt = 1; ; attempt++) {
    let problem;
    try {
      const response = await fetch(url, options);
      if (response.ok) return response;
      problem = `${response.status} ${(await response.text()).slice(0, 2000)}`;
      if (response.status !== 429 && response.status < 500) attempt = Infinity;
    } catch (error) {
      problem = String(error.cause ?? error);
    }
    // The URL and the answer, never the request headers: they hold the credentials.
    const message = `${options.method ?? 'GET'} ${url.split('?')[0]}: ${problem}`;
    if (!retry || attempt >= 5) throw new Error(message);
    // Not on the standard output: a script may print its result there.
    console.error(`${message}\nTrying again.`);
    await sleep(wait * attempt);
  }
}

export function output(name, value) {
  console.log(`${name}=${value}`);
  if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `${name}=${value}\n`);
}

export async function main(commands) {
  const [name, ...args] = process.argv.slice(2);
  try {
    if (!Object.hasOwn(commands, name)) throw new Error(`usage: ${Object.keys(commands).join(' | ')}`);
    await commands[name](...args);
  } catch (error) {
    console.error(`::error::${error.message.replaceAll('\n', '%0A')}`);
    process.exit(1);
  }
}
