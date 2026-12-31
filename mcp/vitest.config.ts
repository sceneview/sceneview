import { defineConfig } from "vitest/config";

export default defineConfig({
  test: {
    // `tsc` also compiles the tests: do not run that second copy.
    exclude: ["**/node_modules/**", "**/dist/**"],
    // No test may reach the production telemetry endpoint. `telemetry.test.ts`
    // turns telemetry back on for itself, with `fetch` replaced.
    env: { SCENEVIEW_TELEMETRY: "0" },
  },
});
