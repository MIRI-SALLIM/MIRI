# Spring MVC 표준 예외가 500으로 나감

- 작성일: 2026-12-06
- 관련: 이슈 #123, 커밋 `fix(api): map Spring MVC standard exceptions to problem+json`

## 무엇이 잘못됐나

`apps/backend-spring`에서 잘못된 메서드(405), 지원하지 않는 본문 형식(415), 빠진 쿼리 파라미터·헤더(400), 형식이 틀린 경로 변수(400)가 모두 500 `INTERNAL_ERROR`로 응답됐다. Light 백엔드 계획(Task 1)을 세우며 1단계 핸들러를 검토하다 발견했고, `GlobalExceptionHandlerTest`에 다섯 경우를 추가해 재현했다.

## 원인

- **설계적 원인**: 1단계 `GlobalExceptionHandler`는 Spring 표준 예외 중 `MethodArgumentNotValidException`, `HttpMessageNotReadableException`, `NoResourceFoundException` 셋만 골라 처리하고 나머지는 `@ExceptionHandler(Exception.class)`가 받게 했다. 클라이언트 오류를 하나씩 나열하는 방식이라 빠진 예외가 서버 오류로 바뀌었다.

## 해결

핸들러가 `ResponseEntityExceptionHandler`를 상속하고 `handleExceptionInternal`을 재정의한다. Spring이 정한 상태 코드로 `CommonError`를 고르고(400, 404, 405, 406, 415, 422, 그 밖의 4xx는 400, 5xx는 500), Spring이 만든 본문은 버린다. 그 본문에는 거절된 요청 값이 들어갈 수 있기 때문이다. `Allow` 같은 헤더는 유지한다. Spring이 400으로 보내는 빈 검증 실패는 `handleMethodArgumentNotValid` 재정의로 지금처럼 422와 `fieldErrors`를 유지한다.

## 재발 방지

`GlobalExceptionHandlerTest`가 405(`Allow` 헤더 포함), 415, 빠진 파라미터·헤더, 경로 변수 형식 오류(본문에 원문 값 없음)를 검사한다. 새 예외 처리를 넣을 때는 Spring 표준 예외 목록 전체가 상속한 기본 처리로 들어오는지 먼저 확인한다.
