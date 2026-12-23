import { apiClient, isTerminalApiError, requestApi } from "@/shared/api";

import { fetchActiveSession, type ActiveSession } from "../api/active-session";

/** 조회에 실패하면 이유와 상관없이 null이다. 경고를 띄우지 못했다고 시작을 막지 않는다. */
export const findActiveSession = (): Promise<ActiveSession | null> =>
  fetchActiveSession().catch(() => null);

/** 세션이 없을 때만 null이다. 일시적인 실패는 던져서 호출한 쪽이 다시 시도하게 한다. */
export const findOwnSession = (): Promise<ActiveSession | null> =>
  fetchActiveSession().catch((error: unknown) => {
    if (isTerminalApiError(error)) {
      return null;
    }

    throw error;
  });

/** 제출했으면 대기 화면, 아니면 질문 화면이다. 상태를 모르면 질문 화면이 다시 확인한다. */
export const resolveResumePath = async (sessionId: string): Promise<string> => {
  try {
    const { meCompleted } = await requestApi(
      apiClient.GET("/api/v1/light/sessions/{id}/status", { params: { path: { id: sessionId } } }),
    );

    return meCompleted ? `/waiting/${sessionId}` : "/light/1";
  } catch {
    return "/light/1";
  }
};
