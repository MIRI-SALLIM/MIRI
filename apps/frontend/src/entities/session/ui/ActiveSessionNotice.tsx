import { Button } from "@/shared/ui/button";

export interface ActiveSessionNoticeProps {
  disabled?: boolean;
  onReplace: () => void;
  onResume: () => void;
  replaceLabel: string;
}

/** 새 세션이 쿠키를 덮어쓰기 전에 알린다(ADR 0015). */
export function ActiveSessionNotice({
  disabled = false,
  onReplace,
  onResume,
  replaceLabel,
}: ActiveSessionNoticeProps) {
  return (
    <div
      className="mt-3 flex flex-col gap-3 rounded-control border border-border bg-canvas p-4 text-left"
      role="status"
    >
      <div className="flex flex-col gap-1">
        <p className="text-sm font-bold text-ink">이 브라우저에 진행 중인 3분 모드가 있어요.</p>
        <p className="text-sm leading-relaxed text-ink-muted">
          새로 시작하면 이전 답과 결과를 다시 볼 수 없어요.
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        <Button className="flex-auto whitespace-nowrap" disabled={disabled} onClick={onResume}>
          이어서 하기
        </Button>
        <Button className="flex-auto whitespace-nowrap" disabled={disabled} onClick={onReplace} variant="secondary">
          {replaceLabel}
        </Button>
      </div>
    </div>
  );
}
