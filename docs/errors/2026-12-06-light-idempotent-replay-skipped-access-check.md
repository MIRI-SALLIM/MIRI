# 멱등성 재생이 Light 세션 소유·만료 검사를 건너뜀

- 작성일: 2026-12-06
- 관련: 이슈 #123, 커밋 `fix(api): check Light session access before idempotent replay`

## 무엇이 잘못됐나

`POST /api/v1/light/sessions/{id}/me/submit`과 `POST /api/v1/light/sessions/{id}/nudge`에 이미 쓴 `Idempotency-Key`를 다시 보내면 세션 ID와 만료 여부와 상관없이 저장된 200 응답이 돌아왔다. 세션 X 참여자가 같은 키로 세션 Y 경로를 부르면 404가 아니라 200이었고, 키를 쓴 뒤 세션이 만료되면 같은 키 재요청이 410이 아니라 200이었다. 계획서 Review Focus 5 위반이다. 브랜치 리뷰에서 발견했고, `LightInputIT.submitReplayStillChecksSessionAndExpiry`와 `LightStatusIT.nudgeReplayStillChecksSessionAndExpiry`로 재현했다(404 기대, 200 응답).

## 원인

- **설계적 원인**: 소유·만료 검사(`LightAccess.requireOwnActive`)를 서비스 안, 즉 `IdempotencyService.execute`에 넘기는 action 안에만 두었다. `execute`는 같은 키의 완료된 기록을 찾으면 action을 부르지 않고 저장된 응답을 돌려주므로, 재생 경로에는 검사가 없었다. 멱등성 기록의 주체가 참여자 ID뿐이라 경로의 세션 ID도 기록을 가르지 않았다.
- **코드적 원인**: `LightInputController.submit`, `LightStatusController.nudge`가 검사 없이 바로 `idempotency.execute`를 불렀다.

## 해결

두 컨트롤러가 `execute` 전에 `LightAccess.checkOwnActive`(락 없는 읽기 전용 검사)를 부른다. 첫 요청이든 재생이든 다른 세션 ID는 404, 만료 세션은 410이다. 첫 요청은 서비스 안에서 세션 행 락을 잡고 같은 검사를 한 번 더 하므로, 검사와 쓰기 사이에 만료되는 경우도 막힌다.

기각한 대안: 경로 세션 ID를 `requestHash`에 넣으면 다른 세션 경로가 404가 아니라 422 `IDEMPOTENCY_KEY_REUSED`가 되고, 만료는 여전히 잡지 못한다. `IdempotencyService`에 사전 조건 콜백을 추가하는 방법은 공통 API를 넓히지만 호출 순서를 바꾸는 것 이상의 효과가 없다.

## 재발 방지

두 IT가 키를 쓴 뒤 다른 세션 경로(404)와 만료 후 재요청(410)을 검사한다. 만료는 멱등성 기록 보존 기간(24시간) 안에 일어나게 해 재생 경로를 실제로 탄다. 멱등성 재생을 붙이는 엔드포인트는 권한·상태 검사가 `execute` 밖에서 먼저 도는지 확인한다.
