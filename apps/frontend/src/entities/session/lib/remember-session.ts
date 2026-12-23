import type { QueryClient } from "@tanstack/react-query";

import { ACTIVE_SESSION_STORAGE_KEY, activeSessionQueryKey } from "../api/active-session";

/**
 * 이 브라우저가 쓸 세션을 바꾼다. 이전 세션이 캐시에 남으면 질문 화면이 그 ID를 다시 저장하므로
 * 무효화하지 않고 지운다.
 */
export const rememberSession = (queryClient: QueryClient, sessionId: string): void => {
  queryClient.removeQueries({ queryKey: activeSessionQueryKey });
  // 공개 세션 ID만 남긴다.
  sessionStorage.setItem(ACTIVE_SESSION_STORAGE_KEY, sessionId);
};
