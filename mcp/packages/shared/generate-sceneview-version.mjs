// Usage: node generate-sceneview-version.mjs [package ...]
import { read, write } from "../../scripts/files.js";

const version = read("gradle.properties").match(/^VERSION_NAME=(.+)$/m)?.[1];
if (!version) throw new Error("VERSION_NAME is missing from gradle.properties");
const packages = process.argv.slice(2);
if (packages.some((name) => !/^[a-z-]+$/.test(name))) throw new Error("Not a package name");
if (!packages.length) packages.push("automotive", "gaming", "healthcare", "interior", "rerun");
for (const name of packages) {
  write(
    `mcp/packages/${name}/src/sceneview-version.ts`,
    `// Generated from the repository VERSION_NAME by mcp/packages/shared/generate-sceneview-version.mjs.\n` +
      `export const SCENEVIEW_VERSION = ${JSON.stringify(version)};\n`,
  );
}
