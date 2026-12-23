import { mkdirSync, readFileSync } from "node:fs";
import { basename, dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { writeIfChanged } from "./write-if-changed.js";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const read = (file) => JSON.parse(readFileSync(resolve(root, file), "utf8"));
const { models } = read("assets/catalog.json");
const { files } = read("assets/manifest.json");
const served = [
  ["website-static/models/platforms/", "https://sceneview.dev/models/platforms/"],
  ["samples/web-demo/site/models/", "https://sceneview.dev/web-demo/models/"],
];

const entries = [];
for (const [prefix, base] of served) {
  for (const file of files) {
    if (!file.path.startsWith(prefix) || !file.path.endsWith(".glb")) continue;
    const filename = basename(file.path);
    // Only the two deployed directories. Prefer the normal model to homepage variants.
    if (filename.includes("_homepage_")) continue;
    const metadata =
      models.find((m) => m.shippedAs?.includes(filename)) ??
      models.find((m) => m.sourceUrl === file.source);
    const author = metadata?.author ?? file.author;
    const license = file.license ?? metadata?.license;
    if (!author || !license || !/^CC(?:0|-BY)/i.test(license)) continue;
    entries.push({
      id: metadata?.id ?? filename,
      name: metadata?.name ?? filename.replace(/\.glb$/, "").replaceAll("_", " "),
      tags: metadata?.tags ?? [],
      url: base + encodeURIComponent(file.path.slice(prefix.length)),
      author,
      license,
      sourceUrl: file.source ?? metadata?.sourceUrl ?? base + filename,
      sizeBytes: file.size,
    });
  }
}
const out = resolve(root, "mcp/src/generated/model-catalog.ts");
mkdirSync(dirname(out), { recursive: true });
writeIfChanged(
  out,
  `// Generated from assets/catalog.json and assets/manifest.json.\nexport const MODEL_CATALOG = ${JSON.stringify(entries, null, 2)};\n`
);
