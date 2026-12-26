import { mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
// @ts-expect-error — plain JS build script, no type declarations.
import { write } from "../scripts/files.js";

/** `npm pack` runs every generator again while other test files import their output. */
describe("write", () => {
  let dir: string;
  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), "write-if-changed-"));
  });
  afterEach(() => {
    rmSync(dir, { recursive: true, force: true });
  });

  it("creates, then leaves an unchanged file untouched", () => {
    const file = join(dir, "generated.ts");
    write(file, "export const A = 1;\n");
    const before = statSync(file);

    write(file, "export const A = 1;\n");
    const after = statSync(file);
    expect(after.ino).toBe(before.ino);
    expect(after.mtimeMs).toBe(before.mtimeMs);
  });

  it("replaces a changed file in one step", () => {
    const file = join(dir, "generated.ts");
    writeFileSync(file, "old");
    const before = statSync(file).ino;

    write(file, "new");
    expect(readFileSync(file, "utf8")).toBe("new");
    // A rename puts another file in place: no reader ever sees an empty one.
    expect(statSync(file).ino).not.toBe(before);
    expect(readdirSync(dir)).toEqual(["generated.ts"]);
  });
});
