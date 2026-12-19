import { readFileSync } from "node:fs";
import { writeIfChanged } from "../../scripts/write-if-changed.js";

const packageNames = process.argv.length > 2
  ? process.argv.slice(2)
  : ["automotive", "gaming", "healthcare", "interior", "rerun"];
if (packageNames.some((packageName) => !/^[a-z-]+$/.test(packageName))) {
  throw new Error("Usage: node generate-sceneview-version.mjs [package-name ...]");
}

const repositoryRoot = new URL("../../../", import.meta.url);
const properties = readFileSync(new URL("gradle.properties", repositoryRoot), "utf8");
const version = properties.match(/^VERSION_NAME=(.+)$/m)?.[1];
if (!version) {
  throw new Error("VERSION_NAME is missing from gradle.properties");
}

for (const packageName of packageNames) {
  writeIfChanged(
    new URL(`../${packageName}/src/sceneview-version.ts`, import.meta.url),
    `// Generated from the repository VERSION_NAME by mcp/packages/shared/generate-sceneview-version.mjs.\n` +
      `export const SCENEVIEW_VERSION = ${JSON.stringify(version)};\n`,
  );
}
