const MINUTE_MS = 60_000;

export const STATUS_POLL_LIMIT_MS = 30 * MINUTE_MS;

/** 기다린 시간이 길수록 드물게 확인하고, 30분이 지나면 멈춘다(ADR 0022). */
export function getStatusInterval(elapsedMs: number): number | false {
  if (elapsedMs < 5 * MINUTE_MS) {
    return 5_000;
  }

  if (elapsedMs < 15 * MINUTE_MS) {
    return 10_000;
  }

  return elapsedMs < STATUS_POLL_LIMIT_MS ? 20_000 : false;
}
