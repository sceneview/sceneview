import type { GenerateModelError } from "./generate-model.js";

/** Never start another request once the generation deadline has passed. */
export function requestSignal(deadline: number, capMs = Infinity): AbortSignal | null {
  const remaining = Math.floor(Math.min(deadline - Date.now(), capMs));
  return remaining > 0 ? AbortSignal.timeout(remaining) : null;
}

/** Fetch can reject with TimeoutError before headers or AbortError while reading the body. */
export function isRequestTimeout(signal: AbortSignal, err: unknown): boolean {
  return (
    signal.aborted ||
    (err instanceof Error && (err.name === "TimeoutError" || err.name === "AbortError"))
  );
}

export function requestTimeout(provider: string): GenerateModelError {
  return {
    ok: false,
    code: "timeout",
    message: `The ${provider} request timed out. Check your account before retrying as the task may still complete and be billed.`,
  };
}

export async function waitForPoll(intervalMs: number, deadline: number): Promise<void> {
  const remaining = deadline - Date.now();
  if (remaining > 0) {
    await new Promise((resolve) => setTimeout(resolve, Math.min(intervalMs, remaining)));
  }
}
