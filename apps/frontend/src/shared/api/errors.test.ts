import { describe, expect, it } from "vitest";

import {
  ApiError,
  createApiError,
  isApiErrorCode,
  isDeepApiErrorCode,
  isTerminalApiError,
  rateLimitMessage,
  shouldRetryQuery,
} from "./errors";

const apiError = (status: number | null) => new ApiError({ status, code: null, kind: "unknown" });

describe("API retry policy", () => {
  it.each([401, 403, 404, 409, 410, 422, 429])("does not retry a %i response", (status) => {
    expect(shouldRetryQuery(0, apiError(status))).toBe(false);
  });

  it("maps a bare 403 response to forbidden", () => {
    const error = createApiError(new Response(null, { status: 403 }), undefined);

    expect(error.kind).toBe("forbidden");
    expect(shouldRetryQuery(0, error)).toBe(false);
  });

  it("retries network and 5xx failures at most twice", () => {
    expect(shouldRetryQuery(0, apiError(null))).toBe(true);
    expect(shouldRetryQuery(1, apiError(500))).toBe(true);
    expect(shouldRetryQuery(2, apiError(503))).toBe(false);
  });

  it("does not retry a request timeout", () => {
    expect(shouldRetryQuery(0, new ApiError({ status: null, code: null, kind: "timeout" }))).toBe(false);
  });
});

describe("API error bodies", () => {
  it("reads the code from a problem+json body", () => {
    const error = createApiError(new Response(null, { status: 410 }), {
      code: "SESSION_EXPIRED",
      status: 410,
      title: "기간이 끝난 진단 세션입니다.",
    });

    expect(error).toMatchObject({ code: "SESSION_EXPIRED", kind: "expired", status: 410 });
  });

  it("still reads the previous envelope used by the deep API", () => {
    const error = createApiError(new Response(null, { status: 409 }), { error: { code: "PLAN_LOCKED" } });

    expect(error).toMatchObject({ code: "PLAN_LOCKED", kind: "conflict" });
  });
});

describe("rate limit message", () => {
  const limited = (retryAfter?: string) =>
    createApiError(
      new Response(null, { headers: retryAfter === undefined ? {} : { "Retry-After": retryAfter }, status: 429 }),
      { code: "RATE_LIMITED" },
    );

  it.each([
    ["1", "요청이 많아요. 약 1분 뒤 다시 시도해 주세요."],
    ["60", "요청이 많아요. 약 1분 뒤 다시 시도해 주세요."],
    ["61", "요청이 많아요. 약 2분 뒤 다시 시도해 주세요."],
    ["3600", "요청이 많아요. 약 60분 뒤 다시 시도해 주세요."],
  ])("rounds %s seconds up to minutes", (retryAfter, message) => {
    expect(rateLimitMessage(limited(retryAfter))).toBe(message);
  });

  it.each([undefined, "0", "-5", "soon"])("gives no time when the header is %s", (retryAfter) => {
    expect(rateLimitMessage(limited(retryAfter))).toBe("요청이 많아요. 잠시 후 다시 시도해 주세요.");
  });

  it("ignores other errors", () => {
    expect(rateLimitMessage(apiError(503))).toBeNull();
    expect(rateLimitMessage(null)).toBeNull();
  });
});

describe("deep API error codes", () => {
  it("keeps distinct deep conflict codes available to callers", () => {
    const error = new ApiError({ status: 409, code: "PLAN_LOCKED", kind: "conflict" });

    expect(isApiErrorCode(error, "PLAN_LOCKED")).toBe(true);
    expect(isDeepApiErrorCode(error, "PLAN_LOCKED")).toBe(true);
    expect(isDeepApiErrorCode(error, "INPUT_LOCKED")).toBe(false);
  });

  it("exposes meeting validation codes for dependent consent and answers", () => {
    const consentError = new ApiError({ status: 422, code: "AI_REQUIRES_PARTNER_SHARING", kind: "validation" });
    const answerError = new ApiError({ status: 422, code: "ADJUSTMENT_REQUIRES_INITIAL_PROPOSAL", kind: "validation" });

    expect(isDeepApiErrorCode(consentError, "AI_REQUIRES_PARTNER_SHARING")).toBe(true);
    expect(isDeepApiErrorCode(answerError, "ADJUSTMENT_REQUIRES_INITIAL_PROPOSAL")).toBe(true);
  });

  it("does not treat an ordinary error as a matching API code", () => {
    expect(isApiErrorCode(new Error("no"), "PLAN_LOCKED")).toBe(false);
  });
});

describe("terminal API errors", () => {
  it.each(["expired", "not-found", "unauthorized"] as const)("treats %s as terminal", (kind) => {
    expect(isTerminalApiError(new ApiError({ status: null, code: null, kind }))).toBe(true);
  });

  it.each(["unavailable", "rate-limited", "unknown", "conflict", "validation"] as const)("does not treat %s as terminal", (kind) => {
    expect(isTerminalApiError(new ApiError({ status: null, code: null, kind }))).toBe(false);
  });

  it.each([new Error("ordinary error"), undefined, null, "error"])("rejects non-ApiError values: %s", (error) => {
    expect(isTerminalApiError(error)).toBe(false);
  });
});
