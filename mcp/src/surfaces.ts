// ─── Tool surfaces ────────────────────────────────────────────────────────────
//
// MCPize supplies per-user credentials and serves the scene generation tools.
// Both hosted transports withhold analyze_project to protect the host's disk.
const LOCAL_ONLY_TOOLS: readonly string[] = [
  "render_3d_preview",
  "create_3d_artifact",
  "generate_scene",
  "analyze_project",
  // Plugin and connector directories do not list servers that hand back
  // AI-generated media as a file or link (Anthropic directory policy, Dec 2026).
  // The hosted server is a coding aid; generation stays in the local server.
  "generate_3d_model",
  // Both shell out to Google's `android` CLI. A Worker cannot spawn a process,
  // so every hosted call failed with an internal error.
  "search_android_docs",
  "fetch_android_doc",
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

/** Only the MCPize bridge can bill a generation to the individual caller. */
export function remoteAllowsKeyedGeneration(): boolean {
  return mcpize;
}

/** Whether the remote server must withhold the tool before dispatch. */
export function isLocalOnlyTool(toolName: string): boolean {
  if (mcpize) return false;
  // With nodejs_compat the Worker exposes its binding through the same
  // process.env lookup that searchModels uses. Check it at request time.
  if (toolName === "search_models") return !process.env.SKETCHFAB_API_KEY?.trim();
  return LOCAL_ONLY_TOOLS.includes(toolName);
}

/** Names the remote server must withhold before dispatch. */
export function getLocalOnlyToolNames(): string[] {
  return [...LOCAL_ONLY_TOOLS, "search_models"].filter(isLocalOnlyTool);
}
