<!-- category: Fixed -->
- **The hosted MCP server lists only tools it can run.** `search_android_docs` and `fetch_android_doc` call Google's `android` CLI, which the server at `mcp.sceneview.dev` cannot start, so every call failed with an internal error. They stay in the local `sceneview-mcp` package.
- **MCP tool descriptions say what each tool does and nothing else.** They no longer tell the assistant when to call a tool or point it at another one, as the Claude directory asks.
