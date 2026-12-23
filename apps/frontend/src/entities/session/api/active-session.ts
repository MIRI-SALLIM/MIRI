import { apiClient, requestApi, type LightComponents } from "@/shared/api";

export type ActiveSession = LightComponents["schemas"]["SessionResponse"];

/** 공개 세션 UUID만 담는다. 답변은 절대 넣지 않는다. */
export const ACTIVE_SESSION_STORAGE_KEY = "activeSessionId";

export const activeSessionQueryKey = ["session", "active"] as const;

/**
 * 참여자 쿠키로 현재 활성 세션을 복구한다. 초대 코드는 여기서만 읽고
 * 웹 저장소에 저장하지 않는다.
 */
export const fetchActiveSession = (): Promise<ActiveSession> =>
  requestApi(apiClient.GET("/api/v1/light/me/session"));
