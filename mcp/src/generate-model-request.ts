/** Bound a provider request and its response body by the generation deadline. */
export function generationRequestSignal(deadline: number): AbortSignal | undefined {
  const remaining = Math.ceil(deadline - Date.now());
  if (remaining <= 0 || Number.isNaN(remaining)) return undefined;
  // Node timers support delays up to a signed 32-bit integer.
  return AbortSignal.timeout(Math.min(remaining, 2_147_483_647));
}
