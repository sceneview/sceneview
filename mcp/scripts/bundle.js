#!/usr/bin/env node
/**
 * Writes the file that npm ships: the compiled server with the packages it uses.
 *
 * `npx sceneview-mcp` used to download these packages on its first start, about 190 requests. On
 * Windows it took 29 to 41 seconds in CI: a client that waits 10 or 30 seconds gives up, and the
 * developer sees a server that does not work.
 *
 * Input: `dist/index.js`, so run it after `tsc`. Output: `dist/sceneview-mcp.js`, and the licenses
 * of what it contains.
 */
import { readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { build } from "esbuild";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
const { metafile } = await build({
  absWorkingDir: root,
  entryPoints: ["dist/index.js"],
  outfile: "dist/sceneview-mcp.js",
  bundle: true,
  platform: "node",
  format: "esm",
  target: "node18",
  legalComments: "none",
  metafile: true,
  logLevel: "error",
  // Ajv is CommonJS: it calls `require` for Node's own modules.
  banner: {
    js: 'import { createRequire } from "node:module";\nconst require = createRequire(import.meta.url);',
  },
});

const folders = new Set(
  Object.keys(metafile.inputs).flatMap((path) => {
    const inPackage = /^(.*node_modules\/(?:@[^/]+\/)?[^/]+)\//.exec(path);
    return inPackage ? [resolve(root, inPackage[1])] : [];
  })
);
const licenses = [...folders].map((folder) => {
  const { name, version, license } = JSON.parse(readFileSync(join(folder, "package.json"), "utf8"));
  const file = readdirSync(folder).find((each) => /^licen[cs]e/i.test(each));
  if (!file) throw new Error(`${name} has no license file: its text must ship with the bundle`);
  const text = readFileSync(join(folder, file), "utf8").trim();
  return `${name} ${version} (${license})\n\n${text}\n`;
});
writeFileSync(
  join(root, "dist/THIRD_PARTY_LICENSES.txt"),
  `dist/sceneview-mcp.js contains these packages.\n\n${licenses.sort().join(`\n${"-".repeat(72)}\n\n`)}`
);
// stderr: `npm pack --json` runs this and keeps stdout for its answer.
console.error(`dist/sceneview-mcp.js: the server and ${licenses.length} packages in one file`);
