import { read, write } from "../../scripts/files.js";

const version = read("gradle.properties").match(/^VERSION_NAME=(.+)$/m)?.[1];
if (!version) throw new Error("VERSION_NAME is missing from gradle.properties");
write(
  "mcp/packages/rerun/src/sceneview-version.ts",
  `// Generated from the repository VERSION_NAME by mcp/packages/shared/generate-sceneview-version.mjs.\n` +
    `export const SCENEVIEW_VERSION = ${JSON.stringify(version)};\n`,
);
