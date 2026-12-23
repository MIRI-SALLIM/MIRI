import { useQuery } from "@tanstack/react-query";
import { Link, useParams } from "react-router-dom";

import { findOwnSession, useResumeSession, type ActiveSession } from "@/entities/session";
import {
  fetchInvitation,
  invitationQueryKey,
  JoinSessionButton,
  type Invitation,
} from "@/features/join-session";
import { isTerminalApiError, rateLimitMessage } from "@/shared/api";
import { Badge } from "@/shared/ui/badge";
import { Button } from "@/shared/ui/button";

const cardClassName = "flex flex-col gap-5 rounded-card border border-border bg-card p-6 sm:p-8";

function InvitationUnavailable() {
  return (
    <div className={cardClassName}>
      <h2 className="text-xl font-extrabold tracking-[-0.02em] text-ink">
        사용할 수 없는 초대 링크예요
      </h2>
      <p className="text-sm leading-relaxed text-ink-muted">
        초대 코드가 만료됐거나 이미 사용됐어요.
      </p>
      <Link
        className="inline-flex min-h-12 items-center justify-center rounded-control border border-border bg-card px-5 py-3 text-base font-bold text-ink transition-colors hover:border-green/50 focus-visible:shadow-focus"
        to="/"
      >
        처음으로
      </Link>
    </div>
  );
}

interface InvitationLoadFailedProps {
  canRetry: boolean;
  isRetrying: boolean;
  message: string;
  onRetry: () => void;
}

function InvitationLoadFailed({ canRetry, isRetrying, message, onRetry }: InvitationLoadFailedProps) {
  return (
    <div className={cardClassName}>
      <h2 className="text-xl font-extrabold tracking-[-0.02em] text-ink">
        초대 내용을 불러오지 못했어요
      </h2>
      <p className="text-sm leading-relaxed text-ink-muted">
        {message}
      </p>
      {canRetry ? (
        <Button disabled={isRetrying} onClick={onRetry} variant="secondary">
          다시 시도
        </Button>
      ) : null}
    </div>
  );
}

function OwnSessionResume({ sessionId }: { sessionId: string }) {
  const resume = useResumeSession();

  return (
    <div className={cardClassName}>
      <h2 className="text-xl font-extrabold tracking-[-0.02em] text-ink">
        이미 참여 중인 초대예요
      </h2>
      <p className="text-sm leading-relaxed text-ink-muted">
        이 브라우저에서 하던 곳부터 이어서 할 수 있어요.
      </p>
      <Button disabled={resume.isPending} fullWidth onClick={() => resume.mutate(sessionId)}>
        이어서 하기
      </Button>
    </div>
  );
}

const normalizeCode = (code: string) => code.trim().toUpperCase();

const belongsTo = (session: ActiveSession | null | undefined, code: string): session is ActiveSession =>
  session != null && normalizeCode(session.invitationCode) === normalizeCode(code);

function InvitationDetails({ invitation, code }: { code: string; invitation: Invitation }) {
  const modeLabel = invitation.mode === "light" ? "3분 모드" : invitation.mode;

  return (
    <div className={cardClassName}>
      <div className="flex flex-col gap-2">
        <p className="text-sm font-bold text-green-strong">함께 답을 맞춰봐요</p>
        <h2 className="text-2xl font-extrabold tracking-[-0.02em] text-ink">
          파트너가 함께 해보자고 초대했어요
        </h2>
      </div>

      <div className="flex flex-wrap gap-2">
        <Badge tone="green">{modeLabel}</Badge>
        <Badge>예상 소요 {invitation.duration}</Badge>
      </div>

      <div className="flex flex-col gap-2 rounded-control bg-canvas p-4">
        <p className="font-bold text-ink">둘 다 답변을 마치면 결과를 동시에 공개해요.</p>
        <p className="text-sm leading-relaxed text-ink-muted">
          답변은 결과가 준비될 때까지 상대에게 보이지 않아요.
        </p>
      </div>

      <JoinSessionButton code={code} />
    </div>
  );
}

export function InvitePage() {
  const { code = "" } = useParams();
  // 참여한 뒤에는 초대 조회가 404라서, 내 세션의 링크인지 먼저 확인한다.
  const ownSessionQuery = useQuery({
    gcTime: 0,
    queryFn: findOwnSession,
    queryKey: ["session", "own", code],
    refetchOnWindowFocus: false,
  });
  const ownSession = belongsTo(ownSessionQuery.data, code) ? ownSessionQuery.data : null;

  // 초대 조회와 참여는 횟수 제한을 함께 쓰므로 받아 둔 초대를 자동으로 다시 조회하지 않는다.
  const invitationQuery = useQuery({
    enabled: code !== "" && ownSessionQuery.isFetched && ownSession === null,
    queryFn: () => fetchInvitation(code),
    queryKey: invitationQueryKey(code),
    refetchOnReconnect: ({ state }) => state.data === undefined,
    refetchOnWindowFocus: false,
    retry: false,
  });
  const limitMessage = rateLimitMessage(invitationQuery.error);
  // 내 세션 확인에 실패했으면 404가 "내가 이미 참여한 초대"일 수도 있어 만료라고 말하지 않는다.
  const isUnavailable = !ownSessionQuery.isError && isTerminalApiError(invitationQuery.error);

  const retryLookup = async () => {
    const own = ownSessionQuery.isError ? await ownSessionQuery.refetch() : ownSessionQuery;

    if (!belongsTo(own.data, code)) {
      await invitationQuery.refetch();
    }
  };

  return (
    <section className="mx-auto flex w-full max-w-3xl flex-col gap-6 px-5 py-16 sm:px-8">
      <div className="flex flex-col gap-3">
        <h1 className="text-2xl font-extrabold tracking-[-0.02em] text-ink">초대 참여</h1>
        <p className="text-base leading-relaxed text-ink-muted">
          초대 링크를 확인하고 두 사람의 답을 시작해 보세요.
        </p>
      </div>

      {ownSession !== null ? (
        <OwnSessionResume sessionId={ownSession.id} />
      ) : invitationQuery.isPending ? (
        <p aria-live="polite" className="text-sm text-ink-muted">
          초대 내용을 불러오는 중이에요
        </p>
      ) : invitationQuery.data === undefined ? (
        isUnavailable ? (
          <InvitationUnavailable />
        ) : (
          <InvitationLoadFailed
            canRetry={limitMessage === null || ownSessionQuery.isError}
            isRetrying={ownSessionQuery.isFetching || invitationQuery.isFetching}
            message={limitMessage ?? "연결 상태를 확인하고 다시 시도해 주세요."}
            onRetry={() => void retryLookup()}
          />
        )
      ) : (
        // A lost join response makes preview refetch return 404; keep its retry key alive.
        <InvitationDetails code={code} invitation={invitationQuery.data} />
      )}
    </section>
  );
}
