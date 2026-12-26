/** What a program that embeds these tools imports: `sceneview-mcp/dist/tools/index.js`. */

import { TOOL_DEFINITIONS } from "./definitions.js";
import type { ToolDefinition } from "./types.js";

export { LLMS_TXT as API_DOCS } from "../generated/llms-txt.js";
export { TOOL_DEFINITIONS } from "./definitions.js";
export { dispatchTool } from "./handler.js";

/** A list of its own: changing it changes nothing here. */
export const getAllTools = (): ToolDefinition[] => [...TOOL_DEFINITIONS];

export const getToolDefinition = (name: string): ToolDefinition | undefined =>
  TOOL_DEFINITIONS.find((tool) => tool.name === name);
