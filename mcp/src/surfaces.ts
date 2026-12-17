// ─── Tool surfaces ────────────────────────────────────────────────────────────
//
// Every SceneView MCP tool is free. There is no paid tier, no API key, no
// gateway: the hosted worker that once served a "Pro" tier was deleted in
// August 2026 and both of its URLs (`/mcp` and `/pricing`) have answered 404
// ever since, so the upsell that pointed at them was removed.
//
// The anonymous HTTP endpoint withholds the generation tools; MCPize serves
// them. Neither may inspect projects or launch a local compiler on the host.
const DISK_TOOLS = ["analyze_project", "compile_kotlin_snippet"];
const GENERATION_TOOLS: readonly string[] = [
  "render_3d_preview",
  "create_3d_artifact",
  "generate_scene",
] as const;

let mcpize = false;

/** Configure the dedicated MCPize process's registry before the server starts. */
export function configureMcpizeTools(tools: { name: string }[]): void {
  // Direct calls still reach the dispatcher's disk-access guard.
  for (const name of DISK_TOOLS) {
    const index = tools.findIndex((tool) => tool.name === name);
    if (index >= 0) tools.splice(index, 1);
  }
  mcpize = true;
}

/** Whether the remote server must withhold the tool before dispatch. */
export function isLocalOnlyTool(toolName: string): boolean {
  return !mcpize && (DISK_TOOLS.includes(toolName) || GENERATION_TOOLS.includes(toolName));
}

/** Names the remote server must withhold before dispatch. */
export function getLocalOnlyToolNames(): string[] {
  return [...GENERATION_TOOLS, ...DISK_TOOLS].filter(isLocalOnlyTool);
}
