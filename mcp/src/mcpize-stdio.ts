import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { createSceneViewServer } from "./server.js";
import { enableMcpizeGenerationTools } from "./surfaces.js";

// MCPize supplies per-user credentials, but every request runs on the host's disk.
enableMcpizeGenerationTools();
await createSceneViewServer({ surface: "remote" }).connect(new StdioServerTransport());
