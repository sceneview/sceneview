/** What every generator does with files. Paths start at the repository root. */

import {
  existsSync,
  mkdirSync,
  readdirSync,
  readFileSync,
  renameSync,
  writeFileSync,
} from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = fileURLToPath(new URL("../../", import.meta.url));

export const read = (path) => readFileSync(resolve(root, path), "utf8");

/**
 * Reads the first of `paths` that exists and that `accepts` takes. `override`, the value of an
 * environment variable, comes before them.
 */
export function readFirst(override, paths, accepts = () => true) {
  const candidates = [...(override ? [resolve(override)] : []), ...paths];
  for (const path of candidates) {
    if (!existsSync(resolve(root, path))) continue;
    const content = read(path);
    if (accepts(content)) return content;
  }
  throw new Error(`No usable file. Tried:\n  ${candidates.join("\n  ")}`);
}

/** The files with this extension in a directory and below, sorted. */
export const list = (directory, extension) =>
  readdirSync(resolve(root, directory), { recursive: true })
    .filter((file) => file.endsWith(extension))
    .sort()
    .map((file) => `${directory}/${file}`);

/**
 * Writes a generated file, only if it changes, and never leaves it half written: `npm pack`, which
 * `package-files.test.ts` runs, runs every generator while other tests import what it generates.
 */
export function write(path, content) {
  const file = resolve(root, path);
  if (existsSync(file) && readFileSync(file, "utf8") === content) return;
  mkdirSync(dirname(file), { recursive: true });
  const temporary = `${file}.${process.pid}.tmp`;
  writeFileSync(temporary, content);
  renameSync(temporary, file);
}
