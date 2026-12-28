/** Finds the sample an assistant means when it does not have the exact id. */
import { getSample, RECIPE_ID_ALIASES, SAMPLES, type Sample } from "./samples.js";

/** Words that say nothing about which sample is meant. */
const NOISE = new Set(
  "a an and android app code compose demo example for how in kotlin my of on sample sceneview screen the to with".split(
    " "
  )
);

const wordsOf = (text: string): string[] =>
  text
    .replace(/([a-z])([A-Z])/g, "$1 $2") // Split ViewNode, keep 3D together.
    .toLowerCase()
    .split(/[^a-z\d]+/)
    .filter((word) => word && !NOISE.has(word));

/** Every id a sample answers to: its own, its recipe file and its screen in the demo app. */
function idsOf(sample: Sample): string[] {
  const aliases = Object.keys(RECIPE_ID_ALIASES).filter(
    (alias) => RECIPE_ID_ALIASES[alias] === sample.id
  );
  return [sample.id, ...aliases, ...(sample.demoId ? [sample.demoId] : [])];
}

const isAndroid = (sample: Sample) => (sample.language ?? "kotlin") === "kotlin";

/** The samples that share the most words with `asked`, best first. */
export function closestSamples(asked: string, limit = 5): Sample[] {
  const words = wordsOf(asked);
  // iOS and web samples answer only a question that names their platform.
  const elsewhere = words.some((word) => /^(?:ios|swift|swiftui|web|html|react|js)$/.test(word));
  return Object.values(SAMPLES)
    .filter((sample) => elsewhere || isAndroid(sample))
    .map((sample) => {
      const ids = new Set(idsOf(sample).flatMap(wordsOf));
      const title = new Set([...wordsOf(sample.title), ...sample.tags.flatMap(wordsOf)]);
      const rest = new Set(wordsOf(sample.description));
      const score = words.reduce(
        (sum, word) => sum + (ids.has(word) ? 3 : title.has(word) ? 2 : rest.has(word) ? 1 : 0),
        0
      );
      return { sample, score };
    })
    .filter(({ score }) => score > 0)
    .sort((a, b) => b.score - a.score)
    .slice(0, limit)
    .map(({ sample }) => sample);
}

/** The one sample that `asked` can only mean: "AR model viewer", `tap-to-place`, `ar-placement`. */
export function findSample(asked: unknown): Sample | undefined {
  if (typeof asked !== "string") return undefined;
  const id = asked
    .trim()
    .toLowerCase()
    .replace(/[\s_]+/g, "-");
  // Several recipes can share a demo. Its own recipe takes precedence over a demo link.
  const exact =
    getSample(asked) ?? getSample(id) ?? Object.values(SAMPLES).find((s) => s.demoId === id);
  if (exact) return exact;
  const words = wordsOf(asked);
  if (words.length < 2) return undefined;
  const candidates = Object.values(SAMPLES).filter((sample) =>
    idsOf(sample).some((id) => {
      const own = wordsOf(id);
      return words.every((word) => own.includes(word));
    })
  );
  const android = candidates.filter(isAndroid);
  const [only, ...others] = android.length ? android : candidates;
  return others.length ? undefined : only;
}

/** One line per sample: an agent reads the list to choose an id, `get_sample` has the rest. */
export function sampleLines(samples: Sample[]): string {
  return samples
    .map((sample) => {
      const platform = isAndroid(sample) ? "" : ` (${sample.language === "swift" ? "iOS" : "web"})`;
      const proof = sample.compiledInCi ? " (compiled in CI)" : "";
      const text = sample.description.replace(/\.?$/, ".");
      return `- \`${sample.id}\`${platform}${proof}: ${text} Tags: ${sample.tags.join(", ")}`;
    })
    .join("\n");
}

export function unknownSample(asked: unknown): string {
  const closest = typeof asked === "string" ? closestSamples(asked) : [];
  return closest.length
    ? `Unknown scenario "${asked}". The closest ones:\n${sampleLines(closest)}\n\nCall \`get_sample\` with one of these ids, or \`list_samples\` for all of them.`
    : `Unknown scenario "${asked}". Call \`list_samples\` to see available options.`;
}

/** The answer of `list_samples`, for a tag or for everything. */
export function listSamples(tag?: string): string {
  const all = Object.values(SAMPLES);
  const wanted = tag?.trim().toLowerCase();
  if (!wanted) {
    return `## All SceneView samples (${all.length})\n\nCall \`get_sample\` with an id for the full code.\n\n${sampleLines(all)}`;
  }
  const tagged = all.filter((sample) => sample.tags.some((each) => each === wanted));
  if (tagged.length) {
    return `## SceneView samples tagged \`${wanted}\` (${tagged.length})\n\nCall \`get_sample\` with an id for the full code.\n\n${sampleLines(tagged)}`;
  }
  const tags = [...new Set(all.flatMap((sample) => sample.tags))].sort().join(", ");
  const closest = closestSamples(wanted);
  const near = closest.length ? ` The closest ones:\n${sampleLines(closest)}\n\n` : " ";
  return `No samples found with tag "${tag}".${near}Available tags: ${tags}`;
}
