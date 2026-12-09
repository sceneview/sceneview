import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { createSceneViewServer } from "./server.js";
import { configureMcpizeTools } from "./surfaces.js";
import { TOOL_DEFINITIONS } from "./tools/index.js";

// MCPize supplies per-user credentials, but every request runs on the host's disk.
configureMcpizeTools(TOOL_DEFINITIONS);
await createSceneViewServer({ surface: "remote" }).connect(new StdioServerTransport());
