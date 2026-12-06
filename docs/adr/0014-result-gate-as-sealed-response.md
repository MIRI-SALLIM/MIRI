# 0014. 결과 공개 게이트는 응답 타입으로 강제한다

## 상태

제안됨

## 배경

결과 조회는 두 사람이 모두 제출하기 전(대기)과 후(공개)에 같은 경로 `GET /api/v1/light/sessions/{id}/result`를 쓴다. 공개 전에 상대의 답이나 유형이 어떤 응답에든 섞이면 서로 예측하는 진단이 무너진다. 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §11이다.

## 결정

`LightResultResponse`를 sealed interface로 두고 `WaitingResultResponse(status, partnerCompleted)`와 `ReadyResultResponse(status, result)` 두 record만 구현하게 한다. 서비스도 sealed `Waiting(partnerCompleted)`/`Ready(ViewerResult)`를 돌려주고 컨트롤러가 `switch`로 응답을 고른다. OpenAPI에는 `oneOf`와 `status` discriminator, 값별 mapping으로 나타낸다.

## 검토한 대안

- 한 DTO에 nullable `result` 필드. 대기일 때 비워 두는 것을 모든 코드 경로가 기억해야 하고, 실수로 채워도 컴파일러가 막지 않는다. 계약에서도 `status`와 `result`의 관계가 드러나지 않는다.
- 대기 중에는 409 같은 오류 응답. 폴링이 정상 흐름인데 오류로 처리하게 되고, `partnerCompleted`를 실을 곳이 없다.

## 결과

- 대기 응답은 타입상 두 필드만 가진다. 누출은 그 record에 필드를 더하는 변경으로만 생기고, `waitingResponseHasExactlyTwoFields`가 잡는다.
- mapping이 없으면 코드 생성기가 스키마 이름을 판별 값으로 읽으므로, mapping과 `status`의 enum 값을 명시한다. `OpenApiContractIT`가 이 구조를 검사한다.
- 응답 DTO가 셋으로 늘고, `oneOf`와 mapping을 springdoc 어노테이션으로 직접 적어야 한다.
