/**
 * What telemetry is told about an answer: whether it held what was asked for, and
 * its size rounded up to a step. Never the answer, never the arguments.
 *
 * The exact size is not sent on purpose. Each reference page has its own length,
 * so an exact number would tell which name a developer looked up.
 */

export type AnswerOutcome = "found" | "partial" | "not_found" | "error";

export interface AnswerSummary {
  outcome: AnswerOutcome;
  /** 0, or the length in characters rounded up to 1000, 2000, 4000… up to 256000. */
  answerSize: number;
}

const SMALLEST_STEP = 1_000;
const LARGEST_STEP = 256_000;

/** How the tools open an answer that has nothing under the name or words asked for. */
const NOTHING_FOUND =
  /^(?:No reference found|No samples found|No category matches|## No [\w ]+ models found|No Android documentation|SceneView \S+ has no package|Unknown (?!tool))/;

/** One name of several was not found: the reference tools write this line for each. */
const ONE_NOT_FOUND = /^No reference found for `/m;

export function sizeStep(characters: number): number {
  if (characters <= 0) return 0;
  let step = SMALLEST_STEP;
  while (step < characters && step < LARGEST_STEP) step *= 2;
  return step;
}

export function summarizeAnswer(result: {
  content: readonly { type: string; text?: unknown }[];
  isError?: boolean;
}): AnswerSummary {
  const text = result.content
    .map((part) => (typeof part.text === "string" ? part.text : ""))
    .join("\n");
  const answerSize = sizeStep(text.length);
  if (NOTHING_FOUND.test(text)) return { outcome: "not_found", answerSize };
  if (result.isError) return { outcome: "error", answerSize };
  return { outcome: ONE_NOT_FOUND.test(text) ? "partial" : "found", answerSize };
}
