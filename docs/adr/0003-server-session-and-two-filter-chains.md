# 0003. 서버 세션과 필터 체인 둘

## 상태

승인됨 (2026-12-05)

## 배경

인증 주체가 둘이다. Light 참여자는 익명이고 초대 코드로 들어오며, Deep 사용자는 카카오로 로그인한다. 두 경우 모두 로그아웃이나 만료 때 서버가 세션을 바로 끊을 수 있어야 한다. 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §5, §10, §15다.

## 결정

256비트 무작위 불투명 토큰을 `HttpOnly`, `Secure`, `SameSite=Lax` 쿠키로 주고, DB에는 비밀값(pepper)을 섞은 HMAC-SHA-256 다이제스트만 저장한다. `SecurityFilterChain`은 둘로 나눈다. `/api/v1/light/**`는 `light_participants.token_hash`로, 사용자 API와 `/api/v1/deep/**`는 `auth_sessions.token_hash`로 인증한다. 두 체인은 2단계에서 1단계의 기본 거부 체인보다 앞에 추가한다.

## 검토한 대안

- JWT. 서명만 확인하므로 만료 전에 끊으려면 차단 목록이라는 서버 상태가 결국 필요하다.
- Spring 기본 `HttpSession`과 Spring Session JDBC. 세션 ID가 DB에 평문으로 저장된다.
- 방문자 전원을 위한 단일 세션 테이블. `light`가 `identity`에 의존하게 된다.

## 결과

- 세션 행을 지우면 즉시 폐기된다. DB가 유출되어도 다이제스트로 토큰을 되살릴 수 없다.
- 인증이 필요한 요청마다 DB 조회가 한 번 생긴다.
- 토큰 발급, 해시, 만료 정리를 직접 구현하고 테스트해야 한다.
- 쿠키 인증이라 사이트 간 요청 위조 방어가 필요하다(0008).
- pepper는 환경 변수로 관리하고, 바꾸면 모든 세션이 무효가 된다.
