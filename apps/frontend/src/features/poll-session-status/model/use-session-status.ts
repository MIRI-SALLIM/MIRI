import { useQuery } from "@tanstack/react-query";
import { useCallback, useEffect, useState } from "react";

import { ApiError, isTerminalApiError } from "@/shared/api";

import { fetchSessionStatus, sessionStatusQueryKey, type SessionStatus } from "../api/session-status";
import { getStatusInterval, STATUS_POLL_LIMIT_MS } from "../lib/status-interval";

const isResultReady = (status: SessionStatus | undefined): boolean =>
  status !== undefined && status.meCompleted && status.partnerCompleted;

export interface SessionStatusResult {
  checkNow: () => void;
  isExpired: boolean;
  isFailed: boolean;
  /** 30분 동안 변화가 없어 자동 확인을 멈춘 상태다. */
  isPaused: boolean;
  isPending: boolean;
  isReady: boolean;
  status: SessionStatus | null;
}

/** 결과가 열리기 전까지만 폴링한다. 준비 완료·만료·언마운트와 30분 경과에서 멈춘다. */
export function useSessionStatus(sessionId: string): SessionStatusResult {
  const [startedAt, setStartedAt] = useState(() => Date.now());
  const [isPaused, setIsPaused] = useState(false);

  const restart = useCallback(() => {
    setStartedAt(Date.now());
    setIsPaused(false);
  }, []);

  const queryKey = sessionStatusQueryKey(sessionId);
  const statusQuery = useQuery({
    queryFn: async ({ client }) => {
      const wasJoined = client.getQueryData<SessionStatus>(queryKey)?.partnerJoined ?? false;
      const status = await fetchSessionStatus(sessionId);

      // 상대가 막 들어왔다면 곧 제출할 수 있으므로 다시 촘촘히 확인한다.
      if (status.partnerJoined && !wasJoined) {
        restart();
      }

      return status;
    },
    queryKey,
    refetchInterval: ({ state }) =>
      isPaused || isTerminalApiError(state.error) || isResultReady(state.data)
        ? false
        : getStatusInterval(Date.now() - startedAt, state.data?.partnerJoined ?? false),
    // 탭으로 돌아올 때의 재조회는 아래에서 간격 초기화와 함께 한 번만 한다.
    refetchOnWindowFocus: false,
  });
  const { refetch } = statusQuery;

  const isReady = isResultReady(statusQuery.data);
  const isFinished = isReady || isTerminalApiError(statusQuery.error);

  const checkNow = useCallback(() => {
    restart();
    void refetch({ cancelRefetch: false });
  }, [refetch, restart]);

  useEffect(() => {
    const timeoutId = setTimeout(() => setIsPaused(true), STATUS_POLL_LIMIT_MS);
    return () => clearTimeout(timeoutId);
  }, [startedAt]);

  useEffect(() => {
    if (isFinished) {
      return undefined;
    }

    const handleVisibilityChange = () => {
      if (document.visibilityState === "visible") {
        checkNow();
      }
    };

    document.addEventListener("visibilitychange", handleVisibilityChange);
    return () => document.removeEventListener("visibilitychange", handleVisibilityChange);
  }, [checkNow, isFinished]);

  return {
    checkNow,
    isExpired: statusQuery.error instanceof ApiError && statusQuery.error.kind === "expired",
    isFailed: statusQuery.isError,
    isPaused: isPaused && !isFinished,
    isPending: statusQuery.isPending,
    isReady,
    status: statusQuery.data ?? null,
  };
}
