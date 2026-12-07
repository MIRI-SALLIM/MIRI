# 0017. Light에는 알림(nudge)을 두지 않음

## 상태

승인됨 (2026-12-08)

## 배경

[제품 스펙](../superpowers/specs/2026-08-05-mirisallim-light-vertical-slice-design.md) §8.2와 [ADR 0004](0004-polling-for-partner-status.md)는 A가 보낸 알림을 B의 다음 상태 응답에 싣게 했다. Light 참여자는 익명이라 서버에 이메일, 문자, 푸시 같은 연락 수단이 없다. 그래서 알림은 B가 화면을 열어 상태를 폴링할 때만 보이고, 재촉이 필요한 사람, 즉 화면을 닫은 B에게는 닿지 않는다. 프론트도 `partnerNudgedAt`을 표시하지 않는다.

## 결정

Light에서 알림을 뺀다. `POST /api/v1/light/sessions/{id}/nudge`, 상태 응답의 `partnerNudgedAt`, `NUDGE_TARGET_UNAVAILABLE`, `NUDGE_RATE_LIMITED`, `light_participants.last_nudged_at`을 없앤다. 재촉은 초대 링크를 다시 공유하는 것으로 한다. 이 결정은 제품 스펙 §8.2와 ADR 0004의 알림 부분을 대체한다. ADR 0004의 폴링 결정은 그대로다.

## 검토한 대안

- 알림 유지. 받아야 할 사람에게 닿지 않는 기능에 엔드포인트, 24시간 제한, 멱등 처리, 열, 테스트를 계속 유지해야 한다.
- 웹 푸시나 연락처 수집. 익명 3분 모드에 권한 요청이나 개인정보 입력을 더하게 되어 Light의 가벼움과 맞지 않는다.

## 결과

- API 표면, 오류 코드 둘, 참여자 행을 쓰는 경로 하나가 줄어든다. 참여자 행을 바꾸는 쓰기는 제출과 토큰 재발급만 남는다.
- `last_nudged_at`은 새 마이그레이션 없이 `V3__light.sql`에서 바로 뺐다. V3는 이 결정과 같은 PR에서 처음 들어가 `develop`, `main`, 배포 DB 어디에도 적용된 적이 없다. 이 브랜치로 V3를 이미 적용한 로컬 DB는 Flyway 체크섬 검증에 실패하므로 지우고 다시 만들어야 한다.
- 화면을 닫은 B를 서버가 다시 부를 방법은 없다. 그 공백은 A가 링크를 다시 보내는 것으로 메운다.
- 프론트의 알림 버튼은 아직 이전 백엔드를 부른다. 이 백엔드로 연동하는 2-3단계에서 버튼을 함께 뺀다.
