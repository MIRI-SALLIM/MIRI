# 0013. 참여자 인증 부품은 Light 체인 안에서만 만든다

## 상태

승인됨

## 배경

Light 체인은 `mrs_participant` 쿠키를 `ParticipantTokenFilter`와 `ParticipantTokenAuthenticationProvider`로 인증한다(0003). Spring Boot는 `AuthenticationProvider` 빈이 하나뿐이면 그것으로 전역 `AuthenticationManager`를 만들고, `Filter` 빈은 서블릿 컨테이너에 모든 요청용으로 자동 등록한다. 2-2단계의 사용자 체인도 같은 애플리케이션 컨텍스트에 들어온다. 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §10이다.

## 결정

필터와 공급자는 빈으로 등록하지 않고 `LightSecurityConfig`의 체인 빈 메서드 안에서 `new`로 만든다. 공급자는 그 체인 전용 `ProviderManager`에만 넣는다.

## 검토한 대안

- 둘 다 빈으로 등록. 공급자가 전역 인증 관리자가 되어 사용자 체인에도 끼어들고, 필터가 `/api/v1/light/**` 밖의 요청에서도 돈다. 막으려면 `FilterRegistrationBean`으로 끄는 설정이 따로 필요하다.
- 하나의 `AuthenticationManager` 빈에 두 공급자를 모두 넣기. 각 체인이 상대 쿠키를 처리할 수 있게 되어 `light`와 `identity`의 분리(0003)가 흐려진다.

## 결과

- 참여자 인증은 Light 체인 안에서만 동작하고, 사용자 체인을 추가해도 서로 영향이 없다.
- 공급자와 필터를 주입받아 바꿀 수 없어, 테스트는 실제 체인을 통과하는 MockMvc 통합 테스트로 한다.
