# 결정 기록(ADR)

`apps/backend-spring`의 되돌리기 어렵거나 면접에서 질문받을 만한 기술 결정을 기록한다. 운영 규칙의 원본은 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §16이다.

## 규칙

- 파일명은 `NNNN-kebab-title.md`이고, 번호는 `0001`부터 빈틈없이 이어진다. 새 ADR은 [`0000-template.md`](0000-template.md)를 복사해 쓴다.
- 본문에는 `## 상태`, `## 배경`, `## 결정`, `## 검토한 대안`, `## 결과` 제목을 모두 둔다. `## 결과`에는 얻는 것과 함께 치르는 비용을 쓴다.
- 상태는 `제안됨`, `승인됨`, `폐기됨(NNNN로 대체)` 중 하나로 시작한다.
- 한 장은 20줄 안팎으로 쓰고 30줄을 넘기지 않는다.
- 변수 이름이나 라이브러리 마이너 버전 같은 사소한 선택은 쓰지 않는다.
- 결정을 내린 PR에 ADR을 함께 넣는다. 사후에 이유를 지어 쓰지 않는다.
- 기록은 고쳐 쓰지 않는다. 결정이 바뀌면 기존 ADR의 상태를 `폐기됨(NNNN로 대체)`로 바꾸고 새 ADR을 추가한다.
- 구현 중 선택이 갈리면 Claude가 ADR 초안을 올리고 사용자가 승인한다.
- 이 색인에 모든 ADR 파일명을 올린다.

`AdrFormatTest`가 파일명, 번호, 제목, 상태, 줄 수, 이 색인을 `./gradlew build`에서 검사한다.

## 색인

| 번호 | 결정 | 상태 |
|---|---|---|
| [0001-postgresql-and-jpa.md](0001-postgresql-and-jpa.md) | PostgreSQL과 Spring Data JPA, 스키마는 Flyway | 승인됨 |
| [0002-rewrite-from-scratch.md](0002-rewrite-from-scratch.md) | 이전 백엔드를 이식하지 않고 처음부터 다시 설계 | 승인됨 |
| [0003-server-session-and-two-filter-chains.md](0003-server-session-and-two-filter-chains.md) | 불투명 토큰 서버 세션과 필터 체인 둘 | 승인됨 |
| [0004-polling-for-partner-status.md](0004-polling-for-partner-status.md) | 상대 상태는 지수 백오프 폴링으로 확인 | 승인됨 |
| [0005-pessimistic-lock-for-concurrent-submit.md](0005-pessimistic-lock-for-concurrent-submit.md) | 동시 제출은 세션 행 `PESSIMISTIC_WRITE`로 직렬화 | 승인됨 |
| [0006-money-as-won-integer.md](0006-money-as-won-integer.md) | 금액은 원 단위 정수(`BigDecimal`, `NUMERIC(19,0)`) | 승인됨 |
| [0007-no-hexagonal-architecture.md](0007-no-hexagonal-architecture.md) | 헥사고날 대신 기능별 패키지와 계층 | 승인됨 |
| [0008-origin-check-instead-of-csrf-token.md](0008-origin-check-instead-of-csrf-token.md) | CSRF 토큰 대신 `SameSite=Lax`와 Origin 정확 일치 검사 | 승인됨 |
| [0009-light-rules-follow-current-screens.md](0009-light-rules-follow-current-screens.md) | Light 결과 규칙은 현재 화면과 이전 백엔드를 따름 | 승인됨 |
| [0010-replay-by-reissuing-token.md](0010-replay-by-reissuing-token.md) | 생성·참여 재시도는 토큰을 새로 발급해 교체 | 승인됨 |
| [0011-rate-limit-fixed-window-in-postgres.md](0011-rate-limit-fixed-window-in-postgres.md) | 속도 제한은 PostgreSQL 고정 창 카운터, 호출자와 별도 커밋 | 승인됨 |
| [0012-idempotency-claim-row-and-replay.md](0012-idempotency-claim-row-and-replay.md) | 멱등성은 1분 임대 선점 행과 24시간 응답 재생 | 승인됨 |
| [0013-participant-auth-scoped-to-light-chain.md](0013-participant-auth-scoped-to-light-chain.md) | 참여자 인증 필터·공급자는 빈이 아니라 Light 체인 안에서만 생성 | 승인됨 |
| [0014-result-gate-as-sealed-response.md](0014-result-gate-as-sealed-response.md) | 결과 공개 게이트는 sealed 응답 타입과 `oneOf`로 강제 | 승인됨 |
| [0015-one-light-session-cookie-per-browser.md](0015-one-light-session-cookie-per-browser.md) | 한 브라우저는 진행 중인 Light 세션 하나만 쓰고 쿠키는 덮어씀 | 승인됨 |
| [0016-first-join-relies-on-unique-slot.md](0016-first-join-relies-on-unique-slot.md) | 첫 참여는 세션 락 대신 유니크 제약으로 경쟁을 가름 | 승인됨 |
| [0017-no-nudge-in-light.md](0017-no-nudge-in-light.md) | Light에는 알림(nudge)을 두지 않고 재촉은 초대 링크 재공유로 함 | 승인됨 |
| [0018-expiry-cleanup-as-hourly-job.md](0018-expiry-cleanup-as-hourly-job.md) | 만료 데이터는 요청 경로가 아니라 매시 정리 작업으로 삭제 | 승인됨 |
| [0019-single-use-login-state-in-postgres.md](0019-single-use-login-state-in-postgres.md) | 로그인 상태는 PostgreSQL에 두고 `DELETE ... RETURNING`으로 한 번만 사용 | 승인됨 |
| [0020-discard-kakao-tokens.md](0020-discard-kakao-tokens.md) | 카카오 토큰은 프로필 조회 뒤 저장하지 않고 버림 | 승인됨 |
| [0021-split-light-and-deep-backends.md](0021-split-light-and-deep-backends.md) | Light만 새 백엔드로 옮기고 로그인은 Deep과 함께 옮김 | 제안됨 |
| [0022-waiting-poll-schedule.md](0022-waiting-poll-schedule.md) | 대기 화면은 점점 드물게 확인하고 30분 뒤 멈춤 | 제안됨 |
