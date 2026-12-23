import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRef, useState, type ReactNode } from "react";
import { useNavigate } from "react-router-dom";

import {
  ACTIVE_SESSION_STORAGE_KEY,
  activeSessionQueryKey,
  ActiveSessionNotice,
  findActiveSession,
  useResumeSession,
} from "@/entities/session";
import { ApiError, createIdempotencyKey } from "@/shared/api";
import { Button } from "@/shared/ui/button";

import { createSession } from "../api/create-session";

export interface StartLightButtonProps {
  className?: string;
  label?: ReactNode;
}

function toMessage(error: unknown): string {
  if (error instanceof ApiError && error.kind === "rate-limited") {
    return "요청이 많아요. 잠시 후 다시 시도해 주세요.";
  }

  return "세션을 시작하지 못했어요. 잠시 후 다시 시도해 주세요.";
}

export function StartLightButton({
  className = "",
  label = "가볍게 맞춰보기",
}: StartLightButtonProps) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const attemptKey = useRef<string | null>(null);

  const [existingSessionId, setExistingSessionId] = useState<string | null>(null);
  const resume = useResumeSession();

  const startSession = useMutation({
    mutationFn: async ({ replace }: { replace: boolean }) => {
      // 키가 있으면 이미 시작을 확인한 요청의 재시도다. 다시 묻지 않는다.
      if (!replace && attemptKey.current === null) {
        const existing = await findActiveSession();

        if (existing !== null) {
          setExistingSessionId(existing.id);
          return null;
        }
      }

      attemptKey.current ??= createIdempotencyKey();
      return createSession(attemptKey.current);
    },
    onSuccess: async (session) => {
      if (session === null) {
        return;
      }

      attemptKey.current = null;
      // 공개 세션 ID만 남긴다.
      sessionStorage.setItem(ACTIVE_SESSION_STORAGE_KEY, session.id);
      await queryClient.invalidateQueries({ queryKey: activeSessionQueryKey });
      navigate("/light/1");
    },
  });

  const isBusy = startSession.isPending || resume.isPending;

  return (
    <>
      <Button
        className={className}
        disabled={isBusy}
        fullWidth
        onClick={() => startSession.mutate({ replace: false })}
      >
        {label}
      </Button>

      {existingSessionId === null ? null : (
        <ActiveSessionNotice
          disabled={isBusy}
          onReplace={() => startSession.mutate({ replace: true })}
          onResume={() => resume.mutate(existingSessionId)}
          replaceLabel="새로 시작하기"
        />
      )}

      {startSession.error === null ? null : (
        <p className="mt-3 text-sm text-red-600" role="alert">
          {toMessage(startSession.error)}
        </p>
      )}
    </>
  );
}
