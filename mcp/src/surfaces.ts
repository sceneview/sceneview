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

let mcpize = false;

/** Configure the dedicated MCPize process's registry before the server starts. */
export function configureMcpizeTools(tools: { name: string }[]): void {
  // Hide the scan from discovery. Direct calls still reach dispatchTool with
  // surface "remote", where the disk-access guard explains how to scan locally.
  const scanIndex = tools.findIndex((tool) => tool.name === "analyze_project");
  if (scanIndex >= 0) tools.splice(scanIndex, 1);
  mcpize = true;
}

/** Whether the remote server must withhold the tool before dispatch. */
export function isLocalOnlyTool(toolName: string): boolean {
  return !mcpize && (toolName === "analyze_project" || GENERATION_TOOLS.includes(toolName));
}

/** Names the remote server must withhold before dispatch. */
export function getLocalOnlyToolNames(): string[] {
  return [...GENERATION_TOOLS, "analyze_project"].filter(isLocalOnlyTool);
}
