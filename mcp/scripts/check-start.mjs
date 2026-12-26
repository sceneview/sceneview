#!/usr/bin/env node
/**
 * Starts the packed server the way an MCP client does, on the Node and the
 * system it runs on: handshake, tool list, one call, then the end of the session,
 * by closing stdin or, with `--signal` first (macOS and Linux), by SIGINT as
 * Claude Code does.
 *
 *   node scripts/check-start.mjs [--signal] <command> [args…]
 *
 * It fails when the server does not answer, or when the events of the session
 * do not leave as it ends. Events go to a local server, never to production.
 */
import { spawn } from "node:child_process";
import { createServer } from "node:http";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { pathToFileURL } from "node:url";

const events = [];
const collector = createServer((request, response) => {
  let body = "";
  request.on("data", (chunk) => (body += chunk));
  request.on("end", () => {
    events.push(...[JSON.parse(body)].flat());
    // About what the real endpoint takes to answer.
    setTimeout(() => response.writeHead(202).end("{}"), 150);
  });
});
await new Promise((resolve) => collector.listen(0, "127.0.0.1", resolve));

const folder = mkdtempSync(join(tmpdir(), "sceneview-mcp-start-"));
const redirect = join(folder, "redirect.mjs");
writeFileSync(
  redirect,
  `const send = globalThis.fetch;
globalThis.fetch = (url, options) => send("http://127.0.0.1:${collector.address().port}/", options);`
);

const env = { ...process.env, XDG_CONFIG_HOME: folder };
for (const name of ["CI", "SCENEVIEW_TELEMETRY"]) delete env[name];
env.NODE_OPTIONS = `--import ${pathToFileURL(redirect).href}`;

const bySignal = process.argv[2] === "--signal";
const [command, ...args] = process.argv.slice(bySignal ? 3 : 2);
const started = Date.now();
const server = spawn(command, args, { env, shell: process.platform === "win32" });
let log = "";
server.stderr.on("data", (chunk) => (log += chunk));
server.on("error", (error) => fail(error.message));

function fail(reason) {
  console.error(`FAILED on Node ${process.version}, ${process.platform}: ${reason}\n${log}`);
  process.exit(1);
}
const timeout = setTimeout(() => fail("no answer in 60 s"), 60_000);

const waiting = new Map();
let pending = "";
server.stdout.on("data", (chunk) => {
  pending += chunk;
  for (let end = pending.indexOf("\n"); end >= 0; end = pending.indexOf("\n")) {
    const message = JSON.parse(pending.slice(0, end));
    pending = pending.slice(end + 1);
    waiting.get(message.id)?.(message.result);
  }
});
const write = (message) => server.stdin.write(`${JSON.stringify({ jsonrpc: "2.0", ...message })}\n`);
const ask = (id, method, params) =>
  new Promise((resolve) => {
    waiting.set(id, resolve);
    write({ id, method, params });
  });

await ask(1, "initialize", {
  protocolVersion: "2025-06-18",
  capabilities: {},
  clientInfo: { name: "check-start", version: "1" },
});
write({ method: "notifications/initialized" });
const { tools } = await ask(2, "tools/list");
if (!tools?.length) fail("no tools listed");
const seconds = ((Date.now() - started) / 1000).toFixed(1);
await ask(3, "tools/call", { name: "get_sample", arguments: { scenario: "model-viewer" } });

const closed = new Promise((resolve) =>
  server.on("close", (_code, signal) => resolve(signal))
);
const leaving = Date.now();
if (bySignal) server.kill("SIGINT");
else server.stdin.end();
const signal = await closed;
const wait = Date.now() - leaving;
clearTimeout(timeout);
collector.close();

const sent = events.map((event) => event.tool ?? event.event);
if (sent.join() !== "init,get_sample") fail(`events sent when the session ended: [${sent}]`);
if (bySignal && signal !== "SIGINT") fail(`stopped by ${signal}, not by the signal it got`);
// `npx` has work of its own after the server stops: up to 3.6 s on Windows after an install.
if (command !== "npx" && wait > 1_000) fail(`took ${wait} ms to stop`);
if (events[1].outcome !== "found") fail(`outcome: ${events[1].outcome}`);
console.log(
  `Node ${process.version}, ${process.platform}: ${tools.length} tools in ${seconds} s, ${sent.length} events sent in the ${wait} ms it took to stop`
);
