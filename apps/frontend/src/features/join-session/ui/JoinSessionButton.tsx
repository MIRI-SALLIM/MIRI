import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRef, useState } from "react";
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

import { joinSession } from "../api/join-session";

export interface JoinSessionButtonProps {
  code: string;
}

const joinErrorMessages: Record<string, string> = {
  INVITATION_UNAVAILABLE: "이 초대 링크는 더 이상 사용할 수 없어요.",
  LIGHT_SLOT_TAKEN: "이 초대는 이미 다른 사람이 참여했어요.",
  RATE_LIMITED: "요청이 많아요. 잠시 후 다시 시도해 주세요.",
  SELF_INVITATION: "내가 만든 초대에는 참여할 수 없어요.",
};

function joinErrorMessage(error: unknown): string {
  const code = error instanceof ApiError ? error.code : null;

  return (
    joinErrorMessages[code ?? ""] ?? "참여하지 못했어요. 잠시 후 다시 시도해 주세요."
  );
}

export function JoinSessionButton({ code }: JoinSessionButtonProps) {
  const navigate = useNavigate();
  const attempt = useRef<{ code: string; key: string } | null>(null);
  const queryClient = useQueryClient();
  const [existingSessionId, setExistingSessionId] = useState<string | null>(null);
  const resume = useResumeSession();

  const joinMutation = useMutation({
    mutationFn: async ({ replace }: { replace: boolean }) => {
      if (attempt.current?.code !== code) {
        // 같은 초대의 재시도가 아닐 때만 덮어쓸 세션이 있는지 확인한다.
        const existing = replace ? null : await findActiveSession();

        if (existing !== null) {
          setExistingSessionId(existing.id);
          return null;
        }

        attempt.current = { code, key: createIdempotencyKey() };
      }
      return joinSession(code, attempt.current.key);
    },
    onSuccess: async (session) => {
      if (session === null) {
        return;
      }

      attempt.current = null;
      sessionStorage.setItem(ACTIVE_SESSION_STORAGE_KEY, session.id);
      await queryClient.invalidateQueries({ queryKey: activeSessionQueryKey });
      navigate("/light/1");
    },
  });

  const isBusy = joinMutation.isPending || resume.isPending;

  return (
    <div className="flex flex-col gap-3">
      <Button
        disabled={isBusy}
        fullWidth
        onClick={() => joinMutation.mutate({ replace: false })}
      >
        {joinMutation.isPending ? "참여하는 중이에요" : "참여하고 시작하기"}
      </Button>
      {existingSessionId === null ? null : (
        <ActiveSessionNotice
          disabled={isBusy}
          onReplace={() => joinMutation.mutate({ replace: true })}
          onResume={() => resume.mutate(existingSessionId)}
          replaceLabel="새 초대에 참여하기"
        />
      )}
      <p aria-live="polite" className="min-h-5 text-sm font-semibold text-ink-muted">
        {joinMutation.isError ? joinErrorMessage(joinMutation.error) : null}
      </p>
    </div>
  );
}
