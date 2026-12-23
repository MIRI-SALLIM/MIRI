# 카카오의 JSON이 아닌 400 응답이 로그인 실패 처리를 벗어남

- 작성일: 2026-12-23
- 관련: 이슈 #125, 커밋 `feat(api): complete Kakao login and issue account session`

## 무엇이 잘못됐나

카카오 토큰 요청이 400이면서 본문이 JSON이 아니면 콜백이 `/login?error=`로 이동하지 않고 예외로 끝났다. 배포했다면 사용자는 500 화면을 봤을 것이다. 구현 중 `KakaoLoginIT.tokenEndpointFailures`에 이 경우를 추가해 발견했고, 커밋 전에 고쳤다.

## 원인

- **코드적 원인**: Spring Security 기본값을 따라 토큰 클라이언트에 `OAuth2ErrorResponseErrorHandler`를 붙였다. 이 핸들러는 400 본문을 OAuth 오류 JSON으로 읽다가 실패하면 `HttpMessageNotReadableException`을 던진다. 토큰 클라이언트는 `RestClientException`만 OAuth 예외로 바꾸고, 인증 필터는 인증 예외만 실패 핸들러로 넘긴다. 그래서 이 예외는 어디에서도 잡히지 않았다.

## 해결

핸들러를 떼고 `RestClient`의 기본 처리를 쓴다. 기본 처리는 본문 형식과 관계없이 상태 코드로 `RestClientException` 계열을 던진다. 우리는 카카오의 세부 오류 코드를 보여 주거나 기록하지 않으므로 잃는 것이 없다. 이 연결 방식은 제거 예정 API이기도 하다.

이 수정은 한 가지 경우만 막았다. 브랜치 리뷰에서 `Content-Type`이 깨진 응답과 줄바꿈이 든 access token도 같은 방식으로 빠져나가고, 뒤의 경우 예외 메시지에 토큰이 들어간다는 점이 드러났다. 그래서 토큰 요청과 프로필 조회의 모든 `RuntimeException`을 고정된 문구의 OAuth 예외로 바꾼다. 로그에는 예외 클래스 이름과 HTTP 상태만 남긴다.

## 재발 방지

`tokenEndpointFailures`가 400·200의 깨진 본문, 401, 429, 500, 시간 초과를 검사하고, `unreadable*`과 `accessTokenThatCannotBeSentIsRejectedAndNotLogged`가 나머지 경우를 검사한다. 외부 응답을 다룰 때는 오류 상태와 깨진 본문이 겹치는 경우를 먼저 의심한다. 필터에서 나는 예외는 `@RestControllerAdvice`가 받지 못하므로 어떤 예외가 실패 핸들러까지 가는지도 확인한다.
