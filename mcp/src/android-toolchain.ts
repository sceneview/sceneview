import { LLMS_TXT } from "./generated/llms-txt.js";

/**
 * The Android toolchain part of the `## Setup` section of `llms.txt`, verbatim: the versions
 * `consumer-floor.yml` tests, the older combinations, and the usual build failures.
 *
 * The setup, troubleshooting and build-error texts quote it. They used to repeat the numbers by
 * hand, and still said Java 17 and AGP 8.7.3 long after the AARs required compileSdk 37.
 */
function between(text: string, start: string, end: string): string {
  const from = text.indexOf(start);
  const to = text.indexOf(end, from);
  if (from < 0 || to < 0) {
    throw new Error(`llms.txt: no text between "${start}" and "${end}"`);
  }
  return text.slice(from, to).trim();
}

export const ANDROID_TOOLCHAIN = between(
  LLMS_TXT,
  "Use `minSdk` 24 or higher",
  "### Imports — copy these"
);
