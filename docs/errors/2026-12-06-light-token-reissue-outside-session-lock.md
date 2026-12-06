# Light 토큰 재발급이 세션 행 락 없이 참여자 행을 덮어씀

- 작성일: 2026-12-06
- 관련: 이슈 #123, 커밋 `fix(api): reissue Light tokens under the session row lock`

## 무엇이 잘못됐나

생성 재시도(`POST /api/v1/light/sessions`, 같은 `Idempotency-Key`)와 참여 재시도(같은 키로 `POST /api/v1/light/invitations/{code}/join`)는 토큰을 새로 발급하며 참여자 행을 고친다. 이 쓰기가 세션 행 락 없이 일어났다. 재발급이 참여자 행을 읽은 뒤 제출이 `completed_at`을 커밋하면, 재발급의 UPDATE가 읽어 둔 옛 값으로 행 전체를 다시 써서 제출이 사라졌다. 알림의 `last_nudged_at`도 같은 방식으로 지워질 수 있다. 계획서 Global Constraints("세션의 모든 쓰기가 세션 행 비관적 락 안에서")와 어긋난다는 브랜치 리뷰 지적에서 출발했고, `LightSessionIT.createRetryKeepsWhatASessionWriterCommittedMeanwhile`과 `LightInvitationIT.joinRetryKeepsWhatASessionWriterCommittedMeanwhile`로 재현했다(재시도 뒤 `completed_at`이 null).

## 원인

- **설계적 원인**: 재발급을 토큰 한 칸만 바꾸는 작은 쓰기로 보고 세션 락 규칙의 예외로 두었다. Hibernate는 기본으로 모든 컬럼을 UPDATE하므로, 락 없이 읽은 엔티티를 고치면 그 사이 커밋된 다른 컬럼 값을 되돌린다.
- **코드적 원인**: `LightSessionService.createOrReissue`가 `findByCreatorKeyHash`로, `LightInvitationService.joinOrReissue`가 락 없이 `findBySessionIdAndRole`로 참여자를 읽고 `replaceToken`을 불렀다.

## 해결

생성 재시도는 `findByCreatorKeyHashForUpdate`로 세션 행을 잠그며 찾고, 그 뒤에 참여자를 읽는다. 참여 재시도는 B 자리가 차 있으면 `findByIdForUpdate`로 세션 행을 잠근 뒤 B를 읽는다. 제출·알림과 같은 락을 기다리므로 재발급은 그들이 커밋한 값을 읽고 덮어쓰지 않는다. 동시 재시도 두 건도 이 락에서 줄을 서므로 늦게 락을 잡은 쪽의 토큰이 남는다.

첫 참여(B 행 INSERT)는 락을 잡지 않고 그대로 둔다. 거기서 락을 잡으면 두 첫 참여의 경쟁에서 진 쪽이 409 `LIGHT_SLOT_TAKEN` 대신 404를 받아 계획서의 API 계약이 바뀐다. INSERT는 기존 행을 덮어쓰지 않으므로 같은 유실은 없다. `@DynamicUpdate`로 바뀐 컬럼만 쓰게 하는 방법은 기각했다. 이 경로만 고칠 뿐 세션 락 규칙을 지키게 하지 않는다.

## 재발 방지

두 IT가 세션 행을 잡고 `completed_at`을 쓴 테스트 트랜잭션을 제출 대신 세워 두고, 재시도가 락에서 기다리는 것을 `pg_stat_activity`로 확인한 뒤 커밋한다. 재시도 뒤에도 `completed_at`이 남아야 한다. 대기 지점을 확인한 뒤 진행하므로 타이밍에 기대지 않는다. 엔티티를 읽어 고치는 쓰기를 더할 때는 세션 행 락을 먼저 잡는지 확인한다.
