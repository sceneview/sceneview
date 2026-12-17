// Manual integration test only. Requires a JDK, Android SDK and Maven access.
// Always use the same stdio server for the first attempt and its correction.
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StdioClientTransport } from "@modelcontextprotocol/sdk/client/stdio.js";

const client = new Client({ name: "check-kotlin-snippet", version: "1" });
const transport = new StdioClientTransport({
  command: process.execPath,
  args: [fileURLToPath(new URL("../dist/index.js", import.meta.url))],
  env: { ...process.env, SCENEVIEW_TELEMETRY: "0" },
});

async function compile(artifact, code, timeoutMs) {
  const result = await client.callTool(
    { name: "compile_kotlin_snippet", arguments: { code, artifact, timeoutMs } },
    undefined,
    { timeout: timeoutMs + 5000 }
  );
  console.log(result.content[0].text);
  assert.ok(result.structuredContent);
  return result.structuredContent;
}

try {
  await client.connect(transport);
  for (const artifact of ["sceneview", "arsceneview"]) {
    const ar = artifact === "arsceneview";
    const view = ar ? "ARSceneView" : "SceneView";
    const code = `import androidx.compose.runtime.Composable
import io.github.sceneview.${ar ? "ar." : ""}${view}
import io.github.sceneview.rememberModelInstance

@Composable fun Viewer() {
  ${view} {
    rememberModelInstance(modelLoader, "chair.glb")?.let {
      ModelNode(modelInstance = it, scaleToUnits = "1")
    }
  }
}`;
    const first = await compile(artifact, code, 90000);
    assert.equal(first.status, "fail");
    assert.ok(
      first.diagnostics.some((d) => d.severity === "error" && d.line === 8 && d.column > 0)
    );
    const fixed = await compile(artifact, code.replace('"1"', "1f"), 60000);
    assert.equal(fixed.status, "pass");
    assert.ok(fixed.durationMs < 60000);
    assert.deepEqual(fixed.symbols, first.symbols);
    for (const symbol of [view, "rememberModelInstance", "ModelNode"]) {
      assert.ok(fixed.symbols.includes(symbol), `Correction lost ${symbol}`);
    }
  }
} finally {
  await client.close();
}
