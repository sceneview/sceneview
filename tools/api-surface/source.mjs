import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { declarations } from "./kotlin.mjs";

export const root = fileURLToPath(new URL("../../", import.meta.url));
function git(...args) {
  return execFileSync("git", args, { cwd: root, encoding: "utf8" }).trim();
}

export function latestTag() {
  const tag = git("tag", "--list", "v*", "--sort=-version:refname")
    .split("\n")
    .find((x) => /^v\d+\.\d+\.\d+$/.test(x));
  if (!tag) throw Error("Fetch release tags or specify --ref");
  return tag;
}

export function readSource(ref) {
  const rev = git("rev-parse", "--verify", "--end-of-options", ref + "^{commit}");
  // Use the budget decisions from the same commit as the API. A change to this train's
  // exclusions must leave the checked-in snapshot of the last release reproducible.
  const exclusionsPath = "tools/api-surface/exclusions.txt";
  const paths = [
    exclusionsPath,
    "sceneview/src/main/*.kt",
    "arsceneview/src/main/*.kt",
    "arsceneview/src/release/*.kt",
    "sceneview-core/src/commonMain/*.kt",
    "sceneview-core/src/androidMain/*.kt",
    ...["sceneview", "arsceneview", "sceneview-core"].map((m) => m + "/api/" + m + ".api"),
  ];
  const version = git("show", rev + ":gradle.properties").match(/^VERSION_NAME=(.+)$/m)[1];
  const files = git(
    "ls-tree",
    "-r",
    "--name-only",
    rev,
    "--",
    "sceneview",
    "arsceneview",
    "sceneview-core",
    exclusionsPath
  )
    .split("\n")
    .filter((f) =>
      paths.some((p) =>
        p.includes("*") ? f.startsWith(p.split("*")[0]) && f.endsWith(".kt") : f === p
      )
    );
  // One batch, with byte counts (not line delimiters) for arbitrary UTF-8.
  const batch = execFileSync("git", ["cat-file", "--batch"], {
    cwd: root,
    maxBuffer: 64 * 1024 * 1024,
    input: files.map((f) => rev + ":" + f + "\n").join(""),
  });
  const items = [],
    dumps = [];
  let pos = 0, exclusions;
  for (const file of files) {
    const start = batch.indexOf(10, pos) + 1;
    const size = Number(batch.toString("ascii", pos, start).split(" ")[2]);
    const text = batch.toString("utf8", start, start + size);
    pos = start + size + 1;
    if (file === exclusionsPath) exclusions = text;
    else if (file.endsWith(".api")) dumps.push(text);
    else {
      try {
        items.push(...declarations(text, file));
      } catch (e) {
        throw Error(file + ": " + e.message, { cause: e });
      }
    }
  }
  if (dumps.length !== 3) throw Error("Expected three JVM API dumps at " + ref);
  return { version, items, dumps, exclusions };
}
