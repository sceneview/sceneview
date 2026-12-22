import { mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
// @ts-expect-error — plain JS build script, no type declarations.
import { writeIfChanged } from "../scripts/write-if-changed.js";

/** `npm pack` runs every generator again while other test files import their output. */
describe("writeIfChanged", () => {
  let dir: string;
  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), "write-if-changed-"));
  });
  afterEach(() => {
    rmSync(dir, { recursive: true, force: true });
  });

  it("creates, then leaves an unchanged file untouched", () => {
    const file = join(dir, "generated.ts");
    expect(writeIfChanged(file, "export const A = 1;\n")).toBe(true);
    const before = statSync(file);

    expect(writeIfChanged(file, "export const A = 1;\n")).toBe(false);
    const after = statSync(file);
    expect(after.ino).toBe(before.ino);
    expect(after.mtimeMs).toBe(before.mtimeMs);
  });

  it("replaces a changed file in one step, from a path or a URL", () => {
    const file = join(dir, "generated.ts");
    writeFileSync(file, "old");
    const before = statSync(file).ino;

    expect(writeIfChanged(pathToFileURL(file), "new")).toBe(true);
    expect(readFileSync(file, "utf8")).toBe("new");
    // A rename puts another file in place: no reader ever sees an empty one.
    expect(statSync(file).ino).not.toBe(before);
    expect(readdirSync(dir)).toEqual(["generated.ts"]);
  });
});
