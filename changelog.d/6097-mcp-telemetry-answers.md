<!-- category: Added -->
- **`sceneview-mcp` tells us which questions it cannot answer ([#6097](https://github.com/sceneview/sceneview/pull/6097)).** Its anonymous usage events now say whether a tool had an answer (`found`, `partial`, `not_found` or `error`) and the size of that answer, rounded up to a step. Never your prompts, your code or the names you look up. `SCENEVIEW_TELEMETRY=0` turns the events off, as before.

<!-- category: Fixed -->
- **The privacy policy of `sceneview-mcp` lists everything its usage events hold ([#6097](https://github.com/sceneview/sceneview/pull/6097)).** It left out the random install ID, the bot score and how long events are kept. A test now keeps the list and the code together, the policy ships in the npm package, and a tool name that is not one of ours is sent as `unknown`.
