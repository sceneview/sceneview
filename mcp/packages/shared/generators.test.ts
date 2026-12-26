import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
import { SCENEVIEW_VERSION } from "../rerun/src/sceneview-version.js";

it("rerun generates code for the version of gradle.properties", () => {
  const properties = readFileSync(new URL("../../../gradle.properties", import.meta.url), "utf8");
  expect(properties.match(/^VERSION_NAME=(.+)$/m)?.[1]).toBe(SCENEVIEW_VERSION);
});
