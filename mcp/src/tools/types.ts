/** What a tool answers. A type, not an interface: the SDK wants an index signature. */
export type ToolResult = {
  content: { type: "text"; text: string }[];
  structuredContent?: Record<string, unknown>;
  isError?: boolean;
  /** `ui.resourceUri` names the widget that shows `structuredContent` (see `../widgets.ts`). */
  _meta?: Record<string, unknown>;
};

/**
 * Hints of the MCP specification, sent as they are in `tools/list`. Every tool sets them: a client
 * reads a missing hint as writing, destructive and open world.
 */
export interface ToolAnnotations {
  readOnlyHint: boolean;
  /** The tool reaches a system beyond this server, such as Sketchfab. */
  openWorldHint: boolean;
  destructiveHint: boolean;
  title: string;
}

type ObjectSchema = {
  type: "object";
  properties?: Record<string, unknown>;
  required?: string[];
  additionalProperties?: boolean;
};

/** Sent as it is in `tools/list`. Each handler checks its own arguments. */
export interface ToolDefinition {
  name: string;
  description: string;
  inputSchema: ObjectSchema;
  outputSchema?: ObjectSchema;
  annotations: ToolAnnotations;
  /** A widget tool names its widget here too: hosts decide from the declaration alone. */
  _meta?: Record<string, unknown>;
}

/** "stdio" runs on the user's own machine, "remote" on a host that several users share. */
export type ServerSurface = "stdio" | "remote";

export interface DispatchContext {
  /** Defaults to "stdio". */
  surface?: ServerSurface;
}
