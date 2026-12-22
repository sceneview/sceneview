import { execFileSync } from "node:child_process";
import { copyFileSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { expect, it } from "vitest";

it("embeds the override, repository snapshot or standalone copy in priority order", () => {
  const root = mkdtempSync(join(tmpdir(), "sceneview-surface-"));
  const script = join(root, "mcp/scripts/embed-api-surface.js");
  function embed(override = "") {
    execFileSync(process.execPath, [script], {
      env: { ...process.env, SCENEVIEW_API_SURFACE: override },
    });
    return readFileSync(join(root, "mcp/src/generated/api-surface.ts"), "utf8");
  }
  try {
    mkdirSync(join(root, "mcp/scripts"), { recursive: true });
    copyFileSync(new URL("../scripts/embed-api-surface.js", import.meta.url), script);
    copyFileSync(
      new URL("../scripts/write-if-changed.js", import.meta.url),
      join(root, "mcp/scripts/write-if-changed.js")
    );
    writeFileSync(join(root, "mcp/package.json"), '{"type":"module"}');
    writeFileSync(join(root, "mcp/sceneview-api.kt"), "local");
    expect(embed()).toContain('API_SURFACE = "local"');
    mkdirSync(join(root, "api-surface"));
    writeFileSync(join(root, "api-surface/sceneview-api.kt"), "repo");
    expect(embed(join(root, "missing.kt"))).toContain('API_SURFACE = "repo"');
    const override = join(root, "override.kt");
    writeFileSync(override, "custom");
    expect(embed(override)).toContain('API_SURFACE = "custom"');
  } finally {
    rmSync(root, { recursive: true, force: true });
  }
});
