import type { GenerateModelError } from "./generate-model.js";

/** Bound the request and its response body. Leave room to retry a stalled poll. */
export function generationRequestSignal(
  deadline: number,
  request: "create" | "poll" = "create"
): AbortSignal | undefined {
  const remaining = Math.ceil(deadline - Date.now());
  if (remaining <= 0 || Number.isNaN(remaining)) return undefined;
  // Node timers support delays up to a signed 32-bit integer.
  const maxMs = request === "poll" ? 30_000 : 2_147_483_647;
  return AbortSignal.timeout(Math.min(remaining, maxMs));
}

export function generationRequestTimeout(
  provider: string,
  createAborted = false
): GenerateModelError {
  const billing = createAborted ? ` ${provider} may still have created and billed the task.` : "";
  return {
    ok: false,
    code: "timeout",
    message: `The ${provider} request exceeded the generation deadline.${billing}`,
  };
}

/** If the next interval would reach the deadline, leave time for one final poll. */
export async function waitForGenerationPoll(
  deadline: number,
  intervalMs: number
): Promise<"next" | "final" | undefined> {
  const remaining = deadline - Date.now();
  if (!(remaining > 0)) return undefined;
  const final = intervalMs >= remaining;
  const delayMs = final ? remaining - Math.min(1_000, Math.ceil(remaining / 2)) : intervalMs;
  if (!final || delayMs > 0) await new Promise<void>((resolve) => setTimeout(resolve, delayMs));
  if (Date.now() >= deadline) return undefined;
  return final ? "final" : "next";
}
