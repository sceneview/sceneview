#!/usr/bin/env node

/** Serves the tools of `./tools.ts` over stdio, as plain text like the version published on npm. */

import { Server } from "@modelcontextprotocol/sdk/server/index.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { CallToolRequestSchema, ListToolsRequestSchema } from "@modelcontextprotocol/sdk/types.js";
import { dispatchTool, TOOL_DEFINITIONS } from "./tools.js";

const server = new Server(
  { name: "interior-design-3d-mcp", version: "1.0.0" },
  { capabilities: { tools: {} } }
);

server.setRequestHandler(ListToolsRequestSchema, async () => ({
  tools: TOOL_DEFINITIONS.map(({ name, description, inputSchema }) => ({ name, description, inputSchema })),
}));

server.setRequestHandler(CallToolRequestSchema, async ({ params }) => {
  const { content, isError } = await dispatchTool(params.name, params.arguments);
  return { content, isError };
});

server.connect(new StdioServerTransport()).catch((err) => {
  console.error("Fatal:", err);
  process.exit(1);
});
