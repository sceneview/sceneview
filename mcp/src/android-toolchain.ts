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

/** What an app must have, and what its build says when it does not. For the AR setup. */
export const ANDROID_TOOLCHAIN_SHORT = `${between(LLMS_TXT, "Use `minSdk` 24 or higher", "AGP 9 enables built-in Kotlin")}

${between(LLMS_TXT, "**If the build fails**", "Do not fall back to 2.x")}

For an older Android Gradle plugin, Kotlin or \`compileSdk\`, call \`debug_issue\` with \`category: "build-error"\`: it lists the versions that work together.`;

export const ANDROID_TOOLCHAIN = between(
  LLMS_TXT,
  "Use `minSdk` 24 or higher",
  "### Imports — copy these"
);
