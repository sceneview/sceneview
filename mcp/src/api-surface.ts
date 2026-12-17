import { API_SURFACE } from "./generated/api-surface.js";
import type { ToolResult } from "./tools/types.js";

export const SURFACE_HINT =
  "Read the exact Kotlin signatures in sceneview://api-surface or call get_api_surface before writing code.";

function declarationName(line: string): string | undefined {
  return line.match(/\b(?:class|interface|object|typealias|fun) (?:<[^>]+> )?(?:\w+\.)?(\w+)/)?.[1];
}

let surfaceNames: Set<string> | undefined;
export function isSurfaceSymbol(name: string): boolean {
  surfaceNames ??= new Set(
    API_SURFACE.split("\n")
      .map(declarationName)
      .filter((n) => n !== undefined)
  );
  return surfaceNames.has(name);
}

// The generator writes one declaration per line. Only class members are
// indented. Keep the enclosing class so a scoped function never looks global.
function slice(section: string, name: string): string | undefined {
  const [pkg, ...lines] = section.split("\n");
  const matches = (line: string) => declarationName(line) === name;
  const kept: string[] = [];
  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (line.endsWith(" {")) {
      const close = lines.indexOf("}", i + 1);
      if (close < 0) throw new Error("Unclosed class in the generated API surface");
      const members = lines.slice(i + 1, close);
      const selected = matches(line) ? members : members.filter(matches);
      if (selected.length) kept.push(line, ...selected, "}");
      i = close;
    } else if (matches(line)) kept.push(line);
  }
  if (!kept.length) return undefined;
  const words = new Set(kept.join("\n").match(/\w+/g));
  const imports = lines.filter(
    (line) => line.startsWith("import ") && words.has(line.split(/[. ]/).pop() ?? "")
  );
  return [pkg, ...imports, ...kept].join("\n");
}

export function getApiSurface(args?: Record<string, unknown>): ToolResult {
  const [name, pkg] = [args?.name, args?.package].map((value) =>
    typeof value === "string" ? value.trim() || undefined : (value ?? undefined)
  );
  if ([name, pkg].some((v) => v !== undefined && typeof v !== "string")) {
    return {
      isError: true,
      content: [{ type: "text", text: "Use strings for name and package." }],
    };
  }
  if (!name && !pkg) return { content: [{ type: "text", text: API_SURFACE }] };
  const [header, ...sections] = API_SURFACE.trimEnd().split("\n\n");
  const selected = sections
    .filter((s) => !pkg || s.startsWith(`package ${pkg}\n`))
    .map((s) => (typeof name === "string" ? slice(s, name) : s))
    .filter(Boolean);
  if (!selected.length) {
    return {
      isError: true,
      content: [
        {
          type: "text",
          text: "No match in the compact surface. See sceneview://api for the full guide.",
        },
      ],
    };
  }
  return { content: [{ type: "text", text: [header, ...selected].join("\n\n") }] };
}
