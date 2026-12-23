const MINUTE_MS = 60_000;

export const STATUS_POLL_LIMIT_MS = 30 * MINUTE_MS;

/** 기다린 시간이 길수록 드물게 확인하고, 30분이 지나면 멈춘다(ADR 0022). */
export function getStatusInterval(elapsedMs: number, partnerJoined: boolean): number | false {
  if (elapsedMs < 2 * MINUTE_MS) {
    return partnerJoined ? 1_000 : 2_000;
  }

  if (elapsedMs < 5 * MINUTE_MS) {
    return 5_000;
  }

  if (elapsedMs < 15 * MINUTE_MS) {
    return 15_000;
  }

  return elapsedMs < STATUS_POLL_LIMIT_MS ? 30_000 : false;
}
