# 0008. CSRF 토큰 대신 Origin 검사

## 상태

승인됨 (2026-12-05)

## 배경

인증은 쿠키로 한다(0003). 브라우저는 다른 사이트가 보낸 요청에도 쿠키를 붙일 수 있어 사이트 간 요청 위조 방어가 필요하다. Spring Security 기본 CSRF 토큰은 토큰 저장소가 필요하고, 프론트가 모든 변경 요청에 토큰을 실어야 한다. 이 API는 상태 비저장 JSON API다. 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §10이다.

## 결정

CSRF 토큰 대신 두 가지로 막는다. 인증 쿠키는 `SameSite=Lax`라 다른 사이트에서 보낸 `POST`, `PUT`, `PATCH`, `DELETE`에는 붙지 않는다. `OriginCheckFilter`는 이 네 메서드의 `Origin` 헤더를 허용 목록(`ALLOWED_ORIGINS`)과 문자열 정확 일치로 비교하고, 없거나 다르면 403 `FORBIDDEN_ORIGIN`으로 끊는다. `SecurityBaselineConfig`는 CSRF 필터와 로그아웃 필터를 끄고, 이 필터를 `HeaderWriterFilter` 바로 뒤에 둔다. 그래서 인가보다 먼저 실행되고 거절 응답에도 보안 헤더가 붙는다.

## 검토한 대안

- Spring 기본 CSRF 토큰. 상태 비저장 체인에 토큰 저장소를 따로 두거나, 프론트가 `XSRF-TOKEN` 쿠키를 읽어 헤더로 되돌려야 한다.

## 결과

- 프론트는 토큰을 다루지 않는다. 규칙이 짧아 `null`, 끝 슬래시, 대소문자 차이, 다른 포트를 거절하는 테스트로 전부 덮는다.
- `Origin`을 보내지 않는 클라이언트(curl, 서버 간 호출)의 변경 요청은 모두 거절된다.
- `GET` 등 안전한 메서드는 검사하지 않으므로, 상태를 바꾸는 `GET` 엔드포인트를 만들면 안 된다.
- `SameSite`는 같은 사이트의 다른 하위 도메인을 막지 못한다. 허용 목록은 배포 환경마다 정확한 출처만 담아야 한다.
