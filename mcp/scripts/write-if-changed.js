import { existsSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

/**
 * Write a generated file, without ever leaving it empty or half written.
 *
 * `npm pack` runs the package's `prepare` script, and `package-files.test.ts`
 * runs `npm pack`: every generator then runs again while other test files
 * import what it generates. `writeFileSync` empties the file before it writes,
 * so such an import could find no exports, and an unrelated test failed. An
 * unchanged file is left alone; a changed one is replaced by a rename.
 *
 * @param {string | URL} file
 * @param {string} content
 * @returns {boolean} whether the file changed
 */
export function writeIfChanged(file, content) {
  const path = file instanceof URL ? fileURLToPath(file) : file;
  if (existsSync(path) && readFileSync(path, "utf8") === content) return false;
  const temporary = `${path}.${process.pid}.tmp`;
  writeFileSync(temporary, content, "utf8");
  renameSync(temporary, path);
  return true;
}
