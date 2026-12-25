import { defineConfig } from "vitest/config";

// `tsc` also compiles the tests: do not run that second copy.
export default defineConfig({ test: { exclude: ["**/node_modules/**", "**/dist/**"] } });
