import { LLMS_TXT } from "./generated/llms-txt.js";

const [, section] =
  LLMS_TXT.match(/(Use `minSdk` 24 or higher[\s\S]*?)### Imports — copy these/) ?? [];
if (!section) throw new Error("llms.txt has no Android toolchain section");

/**
 * The Android toolchain part of the `## Setup` section of `llms.txt`, verbatim: the versions
 * `consumer-floor.yml` tests, the older combinations, and the usual build failures.
 */
export const ANDROID_TOOLCHAIN = section.trim();
