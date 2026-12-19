/**
 * node-reference.ts
 *
 * Parses llms.txt to extract per-node-type API reference sections.
 * Each section starts at a `###` heading and ends just before the next `###` or `##` heading.
 */

export interface NodeSection {
  /** Canonical name as it appears in the `###` heading (e.g. "ModelNode") */
  name: string;
  /** Full heading line (e.g. "ModelNode" or "LightNode") */
  heading: string;
  /** Raw markdown content of the section (heading + body) */
  content: string;
}

// ─── Parsing ─────────────────────────────────────────────────────────────────

/**
 * Extract the bare node-type name from a `###` heading line.
 * Examples:
 *   "Scene — 3D viewport"        → "Scene"
 *   "HitResultNode — surface cursor" → "HitResultNode"
 *   "Primitive geometry nodes"   → "Primitive geometry nodes"
 */
function headingToName(heading: string): string {
  return heading.split(/\s*[—–-]\s*/)[0].trim();
}

/**
 * Parse all `###`-level sections from the full llms.txt content.
 * Returns a map keyed by the bare node-type name (case-insensitive lookup
 * handled separately). Sections of the same name are kept together: `PlaneNode`
 * is a flat quad in 3D and a detected plane in AR.
 */
export function parseNodeSections(llmsTxt: string): Map<string, NodeSection> {
  const sections = new Map<string, NodeSection>();
  const lines = llmsTxt.split("\n");

  let i = 0;
  while (i < lines.length) {
    const line = lines[i];

    if (line.startsWith("### ")) {
      const headingText = line.slice(4).trim(); // text after "### "
      const name = headingToName(headingText);

      // Collect lines until the next `##` or `###` heading
      const bodyLines: string[] = [line];
      i++;
      while (i < lines.length && !lines[i].startsWith("## ") && !lines[i].startsWith("### ")) {
        bodyLines.push(lines[i]);
        i++;
      }

      // Trim trailing blank lines
      while (bodyLines.length > 1 && bodyLines[bodyLines.length - 1].trim() === "") {
        bodyLines.pop();
      }

      const key = name.toLowerCase();
      const content = bodyLines.join("\n");
      const same = sections.get(key);
      if (same) same.content += `\n\n${content}`;
      else sections.set(key, { name, heading: headingText, content });
    } else {
      i++;
    }
  }

  return sections;
}

// ─── Public API ──────────────────────────────────────────────────────────────

/**
 * Look up a node type section by name (case-insensitive).
 *
 * @param sections - The map returned by `parseNodeSections`
 * @param nodeType - User-supplied name, e.g. "ModelNode", "lightnode", "ARScene"
 * @returns The matching `NodeSection`, or `undefined` if not found.
 */
export function findNodeSection(
  sections: Map<string, NodeSection>,
  nodeType: string
): NodeSection | undefined {
  return sections.get(nodeType.toLowerCase());
}

/** Former names that still compile with a warning, or that older code uses. */
const RENAMED: Record<string, string> = {
  arscene: "ARSceneView",
  cameranode: "SecondaryCamera",
  scene: "SceneView",
};

/** The current name of a renamed composable, or `undefined`. */
export function currentName(nodeType: string): string | undefined {
  return RENAMED[nodeType.toLowerCase()];
}

const OTHER_PLATFORM =
  /\b(?:iOS|Swift\w*|Apple|macOS|visionOS|Web|JavaScript|plain JS|Flutter|React Native)\b/;

/** llms.txt without the sections of the other platforms: `ARRecorder` exists on iOS too. */
export function androidSections(llmsTxt: string): string {
  const kept: string[] = [];
  let skipped = 0; // The level of the heading that started the part to leave out.
  let fenced = false;
  for (const line of llmsTxt.split("\n")) {
    if (line.startsWith("```")) fenced = !fenced;
    const heading = fenced ? null : /^(#{2,6}) (.*)/.exec(line);
    if (heading && (!skipped || heading[1].length <= skipped)) {
      skipped = OTHER_PLATFORM.test(heading[2]) ? heading[1].length : 0;
    }
    if (!skipped) kept.push(line);
  }
  return kept.join("\n");
}

/**
 * The paragraphs, table rows and code blocks of llms.txt that show `name`, for a name without a
 * section of its own. Its declaration comes first, then its table rows, calls, plain mentions, and
 * last the code of the other platforms.
 */
export function findMentions(llmsTxt: string, name: string, limit = 3): string[] {
  if (!/^\w+$/.test(name)) return [];
  const ranks = [
    new RegExp(`\\bfun\\s[^(\\n]*\\b${name}\\s*\\(`),
    new RegExp(`^\\|.*\\b${name}\\b`, "m"),
    new RegExp(`\\b${name}\\s*[({]`),
    new RegExp(`\`${name}\``),
  ];
  const found: { rank: number; text: string }[] = [];
  // A fenced block is one piece, empty lines included, with the sentence that introduces it.
  const pieces: string[] = [];
  for (const [piece] of llmsTxt.matchAll(/^```[^\n]*\n[\s\S]*?^```$|^\S(?:.+\n?)*/gm)) {
    const lead = pieces.at(-1)?.trimEnd();
    if (piece.startsWith("```") && lead?.endsWith(":") && !lead.startsWith("```")) {
      pieces[pieces.length - 1] = `${lead}\n\n${piece}`;
    } else pieces.push(piece);
  }
  for (const piece of pieces) {
    let rank = ranks.findIndex((pattern) => pattern.test(piece));
    if (rank < 0) continue;
    if (/^```(?:swift|html|jsx?|tsx?|dart)\b/m.test(piece)) rank += ranks.length;
    const rows = piece.split("\n").filter((row) => new RegExp(`\\b${name}\\b`).test(row));
    found.push({ rank, text: piece.startsWith("|") ? rows.join("\n") : piece.trimEnd() });
  }
  // A long block is a sample of something else.
  const short = found.filter(({ text }) => text.length < 2000);
  return (short.length ? short : found)
    .sort((a, b) => a.rank - b.rank || a.text.length - b.text.length)
    .slice(0, limit)
    .map(({ text }) => text);
}
