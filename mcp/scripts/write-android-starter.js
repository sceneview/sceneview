// Writes the Android project that `get_setup` returns to a directory, so CI can build it.
// Usage, after `npm run build`: node scripts/write-android-starter.js <3d|ar> <directory>
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { getPlatformSetup } from "../dist/platform-setup.js";

const [type, directory] = process.argv.slice(2);
if (!["3d", "ar"].includes(type) || !directory) {
  throw new Error("Usage: write-android-starter.js <3d|ar> <directory>");
}
const answer = getPlatformSetup("android", type);
const files = [...answer.matchAll(/^#### `([^`]+)`\n\n```\w+\n([\s\S]*?)\n```$/gm)];
if (!files.some(([, path]) => path === "app/build.gradle.kts")) {
  throw new Error("No project files in the get_setup answer");
}
for (const [, path, source] of files) {
  const out = resolve(directory, path);
  mkdirSync(dirname(out), { recursive: true });
  writeFileSync(out, `${source}\n`);
  console.log(path);
}
