// ─── Tool surfaces ────────────────────────────────────────────────────────────
//
// Every SceneView MCP tool is free. There is no paid tier, no API key, no
// gateway: the hosted worker that once served a "Pro" tier was deleted in
// August 2026 and both of its URLs (`/mcp` and `/pricing`) have answered 404
// ever since, so the upsell that pointed at them was removed.
//
// The anonymous HTTP endpoint withholds the generation tools. MCPize runs
// them with per-user credentials. Both withhold analyze_project because its
// report would describe the host's filesystem.
const GENERATION_TOOLS: readonly string[] = [
  "render_3d_preview",
  "create_3d_artifact",
  "generate_scene",
] as const;

let withholdGenerationTools = true;

/** Called once by the dedicated MCPize process, before it accepts requests. */
export function enableMcpizeGenerationTools(): void {
  withholdGenerationTools = false;
}

/** Returns true if the remote server must withhold the tool. */
export function isLocalOnlyTool(toolName: string): boolean {
  if (toolName === "analyze_project") return true;
  return withholdGenerationTools && GENERATION_TOOLS.includes(toolName);
}

/** Returns the names of the tools the remote surface does not serve. */
export function getLocalOnlyToolNames(): string[] {
  return [...GENERATION_TOOLS, "analyze_project"].filter(isLocalOnlyTool);
}
