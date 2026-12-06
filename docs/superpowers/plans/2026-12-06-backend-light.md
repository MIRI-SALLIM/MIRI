# 미리살림 백엔드 2-1단계(Light 백엔드) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `apps/backend-spring`에 Light(3분 모드) 전체 흐름(세션 생성, 초대 참여, 자동 저장, 제출, 상태 폴링, 알림, 결과 공개)을 새 API로 구현하고, 그 아래에 이후 단계가 재사용할 공통 인프라(토큰 해시, 속도 제한, 멱등성, 만료 정리)와 1단계에서 남긴 MVC 표준 예외 처리를 깐다.

**Architecture:** `common`(횡단 인프라)과 `light`(`domain`/`application`/`persistence`/`web`)만 채운다. `/api/v1/light/**`는 1단계 기본 거부 체인보다 앞선 별도 `SecurityFilterChain`이 `mrs_participant` 쿠키로 익명 참여자를 인증한다. 결과 계산은 Spring·JPA를 모르는 `light.domain`의 순수 클래스가 하고, 동시 제출은 세션 행 `PESSIMISTIC_WRITE`로 직렬화한다.

**Tech Stack:** Java 21, Spring Boot 4.2.0, Spring Security, Spring Data JPA(Hibernate 7), PostgreSQL 16, Flyway, Jackson 3(`tools.jackson.*`), springdoc-openapi 3.2.1, JUnit 5, AssertJ, Testcontainers, ArchUnit.

**Spec:** `docs/superpowers/specs/2026-12-05-spring-backend-design.md` (§7 구조, §8 데이터, §9 동시성, §10 보안, §11 API, §12 테스트, §13 2단계, §15 보강 결정). Light 화면 규칙의 원본은 이 계획의 "Light 결과 규칙" 절이다(아래 결정 참고).

## 범위와 후속 계획

설계 문서 §13의 2단계(identity + Light)를 셋으로 나눈다. 이 문서는 **2-1**만 다룬다.

- **2-1 Light 백엔드(이 문서)**: MVC 예외 공백, 공통 인프라, Light API 전체.
- **2-2 identity**: 카카오 로그인(가짜 OAuth 공급자), 인증 세션, 사용자 체인, 로그인 속도 제한. 2-1의 `TokenHasher`, `SecureTokens`, `RateLimiter`, `ClientIpResolver`를 재사용한다.
- **2-3 프론트 Light 연동**: 프론트 Light API 경로와 오류 봉투(problem+json) 전환, `openapi.json` 소유권 전환. 프론트 `openapi.json` 하나에 Deep 타입도 들어 있어, 새 계약으로 바꾸면 Deep 화면 타입이 사라지는 문제를 그 계획에서 정한다.

**결정(사용자, 2026-12-06): Light 결과 규칙은 지금 화면과 이전 백엔드의 동작을 따른다.** 설계 문서 §15는 제품 스펙 §9를 원본이라 했지만, 실제 화면은 다른 규칙(저축형/소비형 × 공동/개별 관리 유형, 적중 수 태그라인, 고정 대화 주제)으로 동작한다. 설계 제약 §4(화면 동작은 바꾸지 않음)를 우선한다. Task 10에서 ADR 0009로 남기고 §15를 고친다.

## Global Constraints

- 1단계 계획(`2026-12-05-backend-foundation.md`)의 Global Constraints를 모두 따른다: Boot 4.2.0, Flyway SQL이 스키마 원본(`ddl-auto=validate`), problem+json 오류, 오류 본문·로그에 요청 값 금지(답변·초대 코드·토큰·쿠키·멱등성 키), `Clock` 주입(직접 `Instant.now()` 금지), 모든 응답 `Cache-Control: no-store`, 프로세스 메모리 상태 금지, 커밋 `feat(api):`/`docs:`, `git add <경로>`, 커밋 전 `./gradlew spotlessApply`, 명령은 `apps/backend-spring`에서 Git Bash로 실행.
- `apps/frontend`, `apps/backend`, 루트 `package-lock.json`은 수정하지 않는다. `apps/backend/config/*.json`, `apps/backend/services/light_result.py`는 **문구를 복사하는 원본으로 읽기만** 한다.
- 엔드포인트를 추가하거나 바꾼 Task는 `./gradlew test -Dopenapi.update=true`로 `openapi.json`을 갱신하고 같은 커밋에 넣는다. 그렇지 않으면 `OpenApiContractIT`가 실패한다.
- Light의 모든 경로는 `/api/v1/light/` 아래에 둔다. 이전 경로(`/api/v1/sessions/...`)를 따라가지 않는다(§11). 응답 DTO의 필드 이름은 이전 계약의 이름을 유지해 2-3의 프론트 변경을 줄인다.
- 의존 규칙(ArchUnit, 1단계): `light..domain..`은 Spring·JPA·Hibernate를 import하지 않는다. `..web..`은 `..persistence..`를 import하지 않는다. `light`는 `identity`를 import하지 않는다. `common`은 기능 패키지를 import하지 않는다.
- 세션 수명 7일. 토큰과 멱등성 키는 `TokenHasher` 다이제스트로만 저장한다. 낙관적 락 `version` 컬럼은 두지 않는다. 세션의 모든 쓰기가 세션 행 비관적 락 안에서 일어나므로 필요 없다(§8의 `version`은 이 결정으로 대체). 예외는 첫 참여의 B 행 INSERT 하나다. 이 INSERT는 덮어쓸 기존 행이 없고 `(session_id, role)` 유니크 제약으로 직렬화되며, 경쟁에서 진 쪽이 409 `LIGHT_SLOT_TAKEN`을 받는다(Task 7).
- 통합 테스트는 클래스 이름이 `IT`로 끝나고 `@Import(PostgresContainerConfig.class)`를 쓴다. 시간을 움직이는 테스트는 Task 2의 `MutableClock`을 쓴다.

## Light 결과 규칙 (지금 화면 기준)

출처: `apps/backend/services/light_result.py`, `apps/backend/config/light_types.json`. 답과 예측은 선택지 인덱스 `0..3` 또는 `null`이고, 질문 순서는 `light-v1`의 5문항이다(`spending_style`은 인덱스 2, `shared_expense`는 인덱스 4).

- **유형**: 시간축은 `spending_style` 답이 0·1이면 `spender`, 2·3이면 `saver`이고, `null`이면 `saver`다. 관리축은 `shared_expense` 답이 0·1이면 `separate`, 2·3이면 `joint`이고, `null`이면 `joint`다. 유형 코드는 `<time>_<mgmt>`다. `null` 기본값은 이전 동작을 그대로 옮긴 것이다.
- **서로 맞힘(`mutualHitCount`)**: 5문항 전부에 대해 `A.guess == B.answer`이고 `B.guess == A.answer`이며 네 값이 모두 `null`이 아닌 문항 수.
- **태그라인 단계**: 맞힘 수가 문항 수와 같으면 `ALL`, 3 이상이면 `MOST`, 1 이상이면 `SOME`, 0이면 `NONE`.
- **대화 주제 3개**: 시간축이 같으면 `TIME_SAME`, 다르면 `TIME_DIFFERENT`. 관리축이 같으면 `MGMT_SAME`, 다르면 `MGMT_DIFFERENT`. 그다음 항상 `SHORT_TERM_GOAL`이 온다.
- **비교 문항**: `spending_style`, `shared_expense` 두 개만 보여 준다(금액 문항은 결과에 넣지 않는다). 보는 사람 기준으로 `isHit = myGuess == partnerAnswer`(둘 다 non-null), `isMatch = myAnswer == partnerAnswer`(둘 다 non-null)다.
- **문구**: 태그라인, 대화 주제, 유형·축 문구는 `light_result.py`와 `light_types.json`의 한국어 문장을 글자 그대로 복사한다.

## Review Focus

1. **실패한 시도도 속도 제한에 세어진다.** 없는 초대 코드로 404를 받은 시도도 카운터에 남아, 같은 IP와 코드의 6번째 시도는 429다. 카운터는 업무 트랜잭션이 롤백돼도 커밋돼야 한다. (Task 3, Task 7)
2. **한 IP가 코드를 바꿔 가며 찔러 보면 IP 단위 제한에 걸린다.** 제품 스펙의 (IP, 코드) 키만으로는 코드 열거를 막지 못한다. (Task 7)
3. **A가 자기 초대 링크를 열어 참여를 누르면** 409 `SELF_INVITATION`이고, A의 쿠키와 세션은 그대로다. (Task 7)
4. **제출 뒤의 자동 저장**은 409 `INPUT_LOCKED`이고, 저장된 답은 제출 시점 값 그대로다. 자동 저장과 제출이 같은 세션 행 락을 잡아, 결과가 저장된 답과 어긋나지 않는다. (Task 8)
5. **만료 시각이 지난 세션**은 정리 스케줄러가 돌기 전에도 모든 참여자 API가 410이고, 그 세션의 초대 조회·참여는 "없는 코드"와 똑같은 404다. 다른 세션의 쿠키로 남의 세션 ID를 부르면 404다. (Task 6, Task 7)

## API 요약

| 메서드 | 경로 | 인증 | 성공 응답 | 주요 오류 |
|---|---|---|---|---|
| GET | `/api/v1/light/questions?version=light-v1` | 없음 | 200 `QuestionSetResponse` | 404 `QUESTION_SET_NOT_FOUND` |
| POST | `/api/v1/light/sessions` (`Idempotency-Key` 필수) | 없음 | 201 `SessionResponse` + 쿠키 | 400 `IDEMPOTENCY_KEY_REQUIRED`, 429 `RATE_LIMITED` |
| GET | `/api/v1/light/me/session` | 쿠키 | 200 `SessionResponse` | 401, 410 |
| GET | `/api/v1/light/invitations/{code}` | 없음 | 200 `InvitationResponse` | 404 `INVITATION_UNAVAILABLE`, 429 |
| POST | `/api/v1/light/invitations/{code}/join` (`Idempotency-Key` 선택) | 없음 | 200 `SessionResponse` + 쿠키 | 404, 409 `LIGHT_SLOT_TAKEN`·`SELF_INVITATION`, 429 |
| GET | `/api/v1/light/sessions/{id}/me/input` | 쿠키 | 200 `InputResponse` | 401, 404, 410 |
| PATCH | `/api/v1/light/sessions/{id}/me/input` | 쿠키 | 200 `InputResponse` | 409 `INPUT_LOCKED`, 422 |
| POST | `/api/v1/light/sessions/{id}/me/submit` (`Idempotency-Key` 선택) | 쿠키 | 200 `SubmitResponse` | 410 |
| GET | `/api/v1/light/sessions/{id}/status` | 쿠키 | 200 `SessionStatusResponse` | 410 |
| POST | `/api/v1/light/sessions/{id}/nudge` (`Idempotency-Key` 선택) | 쿠키 | 200 `NudgeResponse` | 409 `NUDGE_TARGET_UNAVAILABLE`, 429 `NUDGE_RATE_LIMITED` |
| GET | `/api/v1/light/sessions/{id}/result` | 쿠키 | 200 `WaitingResultResponse` 또는 `ReadyResultResponse` | 410 |

DTO(모두 `light.web` 아래 record):
- `SessionResponse(UUID id, String invitationCode, String myRole, String status, Instant createdAt, Instant expiresAt)`: `myRole`은 `"A"`/`"B"`, `status`는 `"collecting"`/`"ready"`, `invitationCode`는 6자리 원문이다.
- `InvitationResponse(String mode, String duration, Instant expiresAt)`: `mode = "light"`, `duration = "3분"`.
- `InputResponse(List<Integer> answers, List<Integer> guesses)`, `SaveInputRequest(@NotNull @Size(max = 20) List<@Min(0) @Max(3) Integer> answers, 같은 제약의 guesses)`.
- `SubmitResponse(String status = "submitted", Instant completedAt)`, `NudgeResponse(String status = "sent")`.
- `SessionStatusResponse(boolean meCompleted, boolean partnerJoined, boolean partnerCompleted, Instant partnerNudgedAt, Instant expiresAt)`: `partnerNudgedAt`는 상대가 나에게 알림을 보낸 시각이다.
- `WaitingResultResponse(String status = "waiting", boolean partnerCompleted)`: **이 두 필드만** 가진다. `ReadyResultResponse(String status = "ready", LightResultView result)`. 둘은 `sealed interface LightResultResponse`를 구현하고, OpenAPI에는 `oneOf`와 `discriminator(status)`로 나타난다.
- `LightResultView(int questionCount, int mutualHitCount, String tagline, TypeView myType, TypeView partnerType, List<String> discussionTopics, List<ComparisonView> questions)`, `TypeView(typeCode, typeName, typeDescription, recommendation, time, timeLabel, timeDescription, mgmt, mgmtLabel, mgmtDescription)`(모두 String), `ComparisonView(String questionId, String questionText, Integer myAnswer, String myAnswerLabel, Integer partnerAnswer, String partnerAnswerLabel, Integer myGuess, boolean isHit, boolean isMatch)`. JSON 필드 이름이 `isHit`·`isMatch`가 되도록 `@JsonProperty`를 붙인다.
- `QuestionSetResponse(String version, String title, String description, List<QuestionView> questions)`, `QuestionView(String id, int order, String category, String target, String text, String subText, String type, List<OptionView> options)`, `OptionView(String label, String value, String description)`.

## File Structure

```text
apps/backend-spring/src/main/java/com/mirisallim/
├─ common/
│  ├─ error/      CommonError(코드 추가), GlobalExceptionHandler(MVC 표준 예외)
│  ├─ security/   SecurityProperties(확장), SecurityBaselineConfig(baselineHeaders 공개),
│  │              TokenHasher, SecureTokens, ClientIpResolver
│  ├─ ratelimit/  RateLimitRule, RateLimiter, RateLimitedException
│  ├─ idempotency/ IdempotencyService, IdempotencyRecordStore, IdempotencyException
│  └─ cleanup/    SchedulingConfig, CommonCleanupJob
└─ light/
   ├─ domain/      Role, LightInput, TimeAxis, MgmtAxis, ParticipantType, TaglineTier, TopicKey,
   │               LightQuestionLayout, QuestionPair, LightComparison, ViewerQuestion, ViewerResult,
   │               LightResultCalculator, InviteCodes
   ├─ application/ LightError, LightException, AuthenticatedParticipant, LightContent,
   │               LightProperties, LightAccess, ParticipantAuthenticator, LightSessionService,
   │               LightInvitationService, LightInputService, LightStatusService, LightResultService,
   │               LightDomainConfig, LightCleanupJob
   ├─ persistence/ LightSessionEntity, LightParticipantEntity, LightAnswerEntity, 각 Repository
   └─ web/         컨트롤러, DTO, security/{LightSecurityConfig, ParticipantTokenFilter,
                   ParticipantTokenAuthentication, ParticipantTokenAuthenticationProvider, ParticipantCookies}
src/main/resources/
├─ application.yml (속성 추가), db/migration/V2__rate_limit_and_idempotency.sql, V3__light.sql
└─ light/questions-light-v1.json, light/copy-light-v1.json
src/test/resources/config/application.yml  (테스트 전용 pepper, 정리 스케줄러 끔)
src/test/java/com/mirisallim/support/MutableClock.java, MutableClockConfig.java
docs/adr/0009-light-rules-follow-current-screens.md, 0010-replay-by-reissuing-token.md
```

---

### Task 0: 사전 준비 (사용자 확인이 필요한 작업)

- [x] **Step 1: 작업 트리 확인** — `git status --short`. `develop`에 커밋되지 않은 `package-lock.json` 수정이 남아 있으면 되돌릴지 사용자에게 묻는다. 이 계획의 커밋에는 넣지 않는다.
- [x] **Step 2: 이슈와 브랜치** — 사용자 승인 후 `gh issue create --title "[Backend] 2-1단계: Light 백엔드와 공통 인프라" --body-file <파일>`. 본문은 개요, 이 계획 경로, 선행 조건(#121 병합), 완료 조건(Task 1~10), 검증 명령(`./gradlew clean spotlessCheck build`)이다. 그다음 `git switch develop && git pull --ff-only origin develop && git switch -c feature/<이슈번호>-light-backend`.
- [x] **Step 3: 계획 커밋** — `git add docs/superpowers/plans/2026-12-06-backend-light.md && git commit -m "docs: add Light backend plan"`.

---

### Task 1: Spring MVC 표준 예외를 problem+json으로

**Files:**
- Modify: `common/error/CommonError.java`, `common/error/GlobalExceptionHandler.java`
- Modify(테스트): `src/test/java/com/mirisallim/probe/ProbeController.java`, `common/error/GlobalExceptionHandlerTest.java`

**Interfaces:**
- Produces: `CommonError`에 `METHOD_NOT_ALLOWED`(405), `NOT_ACCEPTABLE`(406), `UNSUPPORTED_MEDIA_TYPE`(415), `RATE_LIMITED`(429), `IDEMPOTENCY_KEY_REQUIRED`(400), `IDEMPOTENCY_IN_PROGRESS`(409), `IDEMPOTENCY_KEY_REUSED`(422)를 추가한다. `title()`은 한국어 한 문장이다.
- `GlobalExceptionHandler`는 `ResponseEntityExceptionHandler`를 상속하고 `handleExceptionInternal`을 재정의한다. Spring이 만든 본문은 버리고 상태 코드로 `CommonError`를 골라 `ProblemFactory`로 만든다(400 → `MALFORMED_REQUEST`, 404 → `NOT_FOUND`, 405/406/415 → 위 코드, 422 → `VALIDATION_FAILED`, 그 밖의 4xx → `MALFORMED_REQUEST`, 5xx → `INTERNAL_ERROR`). 헤더(`Allow` 등)는 유지한다. `MethodArgumentNotValidException`의 `fieldErrors`(필드명과 제약 이름만)는 지금처럼 유지한다. `MethodArgumentTypeMismatchException`은 400 `MALFORMED_REQUEST`다.

- [x] **Step 1: 실패하는 테스트 작성** — `ProbeController`에 `GET /probe/param`(`@RequestParam String q`), `GET /probe/header`(`@RequestHeader("X-Probe") String h`), `GET /probe/uuid/{id}`(`@PathVariable UUID id`)를 추가한다. `GlobalExceptionHandlerTest`에 다음을 추가한다.
  - `wrongMethodReturns405WithAllowHeader`: `POST /probe/domain`이 405, `$.code == "METHOD_NOT_ALLOWED"`, `Allow` 헤더에 `GET`.
  - `unsupportedMediaTypeReturns415`: `POST /probe/validate`를 `text/plain`으로 보내면 415, `$.code == "UNSUPPORTED_MEDIA_TYPE"`.
  - `missingParamReturns400`, `missingHeaderReturns400`: 400, `$.code == "MALFORMED_REQUEST"`.
  - `pathTypeMismatchReturns400WithoutEcho`: `/probe/uuid/secret-xyz`가 400이고, 본문에 `secret-xyz`가 없다.
  - 기존 테스트 4개는 그대로 통과한다.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.error.*"`. Expected: 새 테스트가 500으로 FAIL.
- [x] **Step 3: 구현** — 위 Interfaces대로 만든다.
- [x] **Step 4: 통과 확인** — 같은 명령, 그리고 `./gradlew test`. Expected: 전부 PASS.
- [x] **Step 5: Commit** — `git commit -m "fix(api): map Spring MVC standard exceptions to problem+json"`.

---

### Task 2: 토큰 해시, 안전한 토큰, 클라이언트 IP, 테스트 시계

**Files:**
- Create: `common/security/{TokenHasher,SecureTokens,ClientIpResolver}.java`, `src/test/resources/config/application.yml`, `src/test/java/com/mirisallim/support/{MutableClock,MutableClockConfig}.java`
- Modify: `common/security/SecurityProperties.java`, `common/security/SecurityBaselineConfig.java`(`baselineHeaders`를 `public static`으로), `src/main/resources/application.yml`, `.env.example`
- Test: `common/security/{TokenHasherTest,SecureTokensTest,ClientIpResolverTest}.java`

**Interfaces:**
- Produces:
  - `record SecurityProperties(Set<String> allowedOrigins, String tokenPepper, List<String> trustedProxies)`. `application.yml`에 `token-pepper: ${TOKEN_PEPPER:}`, `trusted-proxies: ${TRUSTED_PROXIES:}`를 넣는다.
  - `@Component TokenHasher(SecurityProperties)`: pepper가 null이거나 32자 미만이면 생성자에서 `IllegalStateException`을 던져 기동을 막는다. `String hash(String value)`는 HMAC-SHA-256 소문자 hex(64자)를 돌려준다.
  - `@Component SecureTokens`: `String newToken()`은 `SecureRandom` 32바이트를 패딩 없는 base64url(43자)로 만든다.
  - `@Component ClientIpResolver(SecurityProperties)`: `String resolve(HttpServletRequest)`. `remoteAddr`가 `trustedProxies`(CIDR, `IpAddressMatcher`) 중 하나와 맞을 때만 `X-Forwarded-For`를 오른쪽부터 읽어, 신뢰 대역이 아닌 첫 주소를 돌려준다. 그 밖에는 `remoteAddr`다.
  - 테스트 전용 `config/application.yml`: `mirisallim.security.token-pepper`(64자 고정 문자열), `mirisallim.cleanup.enabled: false`. `classpath:/config/`는 메인 `application.yml`을 가리지 않고 덮어쓴다.
  - `MutableClock extends Clock`: `set(Instant)`, `advance(Duration)`, UTC. `MutableClockConfig`는 `@TestConfiguration`이고 `@Primary MutableClock` 빈(초기값 `2026-12-01T00:00:00Z`)을 제공한다.

- [x] **Step 1: 실패하는 테스트 작성**
  - `TokenHasherTest`: `sameInputSameDigest`, `differentPepperDifferentDigest`, `digestIsLowerHex64`, `shortPepperFailsFast`(31자면 `IllegalStateException`), `blankPepperFailsFast`.
  - `SecureTokensTest`: `tokenIs43UrlSafeChars`(`[A-Za-z0-9_-]{43}`), `tokensDiffer`(1,000개가 모두 다름).
  - `ClientIpResolverTest`: `ignoresForwardedForWithoutTrustedProxy`, `usesForwardedForFromTrustedProxy`(`trustedProxies=["10.0.0.0/8"]`, remote `10.0.0.5`, XFF `203.0.113.7, 10.0.0.9`이면 `203.0.113.7`), `spoofedLeftmostIsIgnored`(XFF `1.1.1.1, 203.0.113.7`이면 `203.0.113.7`).
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.security.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces대로 만든다. `.env.example`에 `TOKEN_PEPPER=`, `TRUSTED_PROXIES=`, `ALLOWED_ORIGINS=`를 추가한다.
- [x] **Step 4: 통과 확인** — `./gradlew test`. Expected: 전부 PASS(기존 IT는 테스트 pepper로 기동).
- [x] **Step 5: Commit** — `git commit -m "feat(api): add token hashing, secure tokens and client IP resolution"`.

---

### Task 3: DB 기반 속도 제한

**Files:**
- Create: `src/main/resources/db/migration/V2__rate_limit_and_idempotency.sql`(이 Task와 Task 4의 두 테이블), `common/ratelimit/{RateLimitRule,RateLimiter,RateLimitedException}.java`
- Test: `common/ratelimit/RateLimiterIT.java`

**Interfaces:**
- Produces:
  - SQL: `rate_limit_counters(bucket_key text, window_start timestamptz, count integer not null, primary key (bucket_key, window_start))`. `idempotency_records`는 Task 4 정의대로 같은 파일에 만든다.
  - `record RateLimitRule(String name, int limit, Duration window)`.
  - `@Component RateLimiter(JdbcTemplate, TokenHasher, Clock)`: `void acquire(RateLimitRule rule, String subject)`. 한도를 넘으면 `RateLimitedException`(`CommonError.RATE_LIMITED`)을 던진다. 키는 `rule.name() + ":" + tokenHasher.hash(subject)`이고, 창 시작은 `now`를 `window`로 내림한 시각이다. `INSERT ... ON CONFLICT (bucket_key, window_start) DO UPDATE SET count = rate_limit_counters.count + 1 RETURNING count`로 원자적으로 센다. **`@Transactional(propagation = REQUIRES_NEW)`**로 호출자의 롤백과 무관하게 커밋한다.

- [x] **Step 1: 실패하는 테스트 작성** — `RateLimiterIT`(`@SpringBootTest`, Postgres, `MutableClockConfig`):
  - `allowsUpToLimitThenRejects`: limit 3에서 3번 통과, 4번째 `RateLimitedException`.
  - `newWindowResets`: 창 길이만큼 시계를 옮기면 다시 통과.
  - `subjectsAreIndependent`.
  - `countSurvivesCallerRollback`: `TransactionTemplate` 안에서 `acquire`를 부른 뒤 예외로 롤백해도, 그 버킷의 `count`가 DB에 1로 남아 있다.
  - `concurrentAcquireNeverExceedsLimit`: 스레드 20개가 limit 5에 동시에 들어가면 성공이 정확히 5개다.
  - `subjectIsStoredOnlyAsDigest`: 테이블의 `bucket_key`에 원문 subject가 들어 있지 않다.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.ratelimit.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces대로 만든다.
- [x] **Step 4: 통과 확인** — `./gradlew test`(`MigrationIT` 포함). Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add database-backed rate limiter"`.

---

### Task 4: 멱등성 기록

**Files:**
- Create: `common/idempotency/{IdempotencyService,IdempotencyRecordStore,IdempotencyException}.java`(테이블은 Task 3의 V2)
- Test: `common/idempotency/IdempotencyServiceIT.java`

**Interfaces:**
- Produces:
  - SQL(V2): `idempotency_records(subject text, operation text, key_hash text, request_hash text not null, state text not null check (state in ('IN_PROGRESS','COMPLETED')), response_body jsonb, expires_at timestamptz not null, primary key (subject, operation, key_hash))`.
  - `@Component IdempotencyService`: `<T> T execute(String subject, String operation, String key, String requestHash, Class<T> responseType, Supplier<T> action)`.
    - `key == null`이면 `action.get()`만 한다.
    - 키가 비었거나 255자를 넘으면 `MALFORMED_REQUEST`다.
    - 선점: `IdempotencyRecordStore`(별도 빈, 각 메서드 `REQUIRES_NEW`)가 `INSERT ... ON CONFLICT DO UPDATE ... WHERE idempotency_records.expires_at <= :now`로 IN_PROGRESS 행을 잡는다. 만료된 기록은 없는 것으로 본다.
    - 선점에 성공하면 `action`을 실행한다. 성공하면 COMPLETED와 JSON 본문을 저장한다(보관 24시간). 예외가 나면 선점 행을 지우고 다시 던진다.
    - 선점에 실패하면 기존 행을 본다. `request_hash`가 다르면 `IDEMPOTENCY_KEY_REUSED`(422), IN_PROGRESS면 `IDEMPOTENCY_IN_PROGRESS`(409), COMPLETED면 저장된 본문을 `responseType`으로 역직렬화해 돌려준다.
    - 키는 `TokenHasher`로 해시해 저장한다.
    - IN_PROGRESS 선점 행의 `expires_at`은 1분 뒤다. 처리 중에 프로세스가 죽어도 같은 키의 재시도가 24시간 동안 409에 묶이지 않는다.
    - 트랜잭션 안에서 부르면 `IllegalStateException`이다. 바깥 트랜잭션이 나중에 롤백되면 커밋되지 않은 작업의 응답이 재생되기 때문이다. 그래서 Task 8·9는 `execute`를 트랜잭션 밖(컨트롤러)에서 부르고, `action`이 서비스의 트랜잭션 메서드를 호출한다.
  - `IdempotencyException extends DomainException`.

- [x] **Step 1: 실패하는 테스트 작성** — `IdempotencyServiceIT`(`record Echo(int n)` 응답):
  - `noKeyRunsEveryTime`: 키 없이 두 번 부르면 action이 2회 실행된다.
  - `sameKeyReplaysStoredResponse`: 두 번째 호출은 action을 실행하지 않고 첫 응답과 같은 `Echo`를 돌려준다.
  - `sameKeyDifferentRequestIs422`.
  - `failedActionReleasesKey`: 첫 action이 예외면, 같은 키의 재시도에서 action이 다시 실행된다.
  - `concurrentSameKeyRunsActionOnce`: 스레드 2개가 동시에 들어가 action이 1회 실행되고, 다른 하나는 409이거나 재생이다.
  - `expiredRecordIsTreatedAsAbsent`: 시계를 24시간 넘게 옮기면 action이 다시 실행된다.
  - `keyIsStoredOnlyAsDigest`.
  - `blankOrOversizedKeyIsMalformed`, `abandonedClaimIsRetriableAfterItsLease`, `refusesToRunInsideCallerTransaction`.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.idempotency.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces대로 만든다. 직렬화는 컨텍스트의 Jackson 3 `JsonMapper`로 한다.
- [x] **Step 4: 통과 확인** — `./gradlew test`. Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add idempotency record service"`.

---

### Task 5: Light 도메인 규칙(순수 Java)

**Files:**
- Create: `light/domain/*.java`(File Structure 목록)
- Test: `src/test/java/com/mirisallim/light/domain/{LightResultCalculatorTest,LightComparisonViewerTest,InviteCodesTest,LightInputTest}.java`

**Interfaces:**
- Produces:
  - `enum Role { A, B; Role other(); }`
  - `record LightInput(List<Integer> answers, List<Integer> guesses)`: `null` 원소를 허용하는 불변 리스트다. `static LightInput empty(int questionCount)`. `boolean fits(int questionCount, int optionCount)`는 두 리스트 길이가 `questionCount`이고 값이 `null` 또는 `0..optionCount-1`인지 본다.
  - `enum TimeAxis { SAVER, SPENDER }`, `enum MgmtAxis { JOINT, SEPARATE }`, `record ParticipantType(TimeAxis time, MgmtAxis mgmt) { String code(); }`(`"saver_joint"` 형식).
  - `enum TaglineTier { ALL, MOST, SOME, NONE }`, `enum TopicKey { TIME_SAME, TIME_DIFFERENT, MGMT_SAME, MGMT_DIFFERENT, SHORT_TERM_GOAL }`.
  - `record LightQuestionLayout(int questionCount, int optionCount, String spendingStyleId, int spendingStyleIndex, String sharedExpenseId, int sharedExpenseIndex)`.
  - `record QuestionPair(String questionId, Integer aAnswer, Integer bAnswer, Integer aGuess, Integer bGuess)`.
  - `record LightComparison(int questionCount, int mutualHitCount, TaglineTier tagline, ParticipantType aType, ParticipantType bType, List<TopicKey> topics, List<QuestionPair> pairs)`: A 기준 정규 결과이고 JSON으로 캐시된다. `ViewerResult forViewer(Role viewer)`.
  - `record ViewerQuestion(String questionId, Integer myAnswer, Integer partnerAnswer, Integer myGuess, boolean hit, boolean match)`, `record ViewerResult(int questionCount, int mutualHitCount, TaglineTier tagline, ParticipantType myType, ParticipantType partnerType, List<TopicKey> topics, List<ViewerQuestion> questions)`.
  - `final class LightResultCalculator`: `LightComparison calculate(LightQuestionLayout layout, LightInput a, LightInput b)`. 규칙은 "Light 결과 규칙" 절을 따른다.
  - `final class InviteCodes`: `ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"`(0·O·1·I·L 제외), `static String generate(RandomGenerator)`(6자). `static Optional<String> normalize(String raw)`는 공백을 자르고 대문자로 바꾸고 선택적 `MRS-` 접두사를 떼며, 6자가 모두 알파벳 안에 있을 때만 값을 돌려준다.

- [x] **Step 1: 실패하는 테스트 작성** (`L = new LightQuestionLayout(5, 4, "spending_style", 2, "shared_expense", 4)`)
  - `classifiesByIndexTwoAndFour`(파라미터화): 답 2번 위치 `0,1,2,3,null`은 `SPENDER, SPENDER, SAVER, SAVER, SAVER`, 4번 위치 `0,1,2,3,null`은 `SEPARATE, SEPARATE, JOINT, JOINT, JOINT`.
  - `mutualHitRequiresBothGuessesAndNoNulls`: A 답 `[0,1,2,3,0]`, B 답 `[1,1,2,0,null]`, A 예측 `[1,1,2,0,null]`, B 예측 `[0,1,2,0,0]`이면 `mutualHitCount == 3`(인덱스 0, 1, 2. 인덱스 3은 A의 예측만 맞고, 인덱스 4는 `null`이 있다).
  - `taglineTiers`: 맞힘 5는 `ALL`, 3·4는 `MOST`, 1·2는 `SOME`, 0은 `NONE`.
  - `topicsFollowAxes`: 두 유형이 `saver_joint`와 `spender_joint`면 `[TIME_DIFFERENT, MGMT_SAME, SHORT_TERM_GOAL]`.
  - `pairsOnlyContainTwoPublicQuestions`: `pairs`의 id가 정확히 `[spending_style, shared_expense]`다.
  - `LightComparisonViewerTest.viewerBSeesSwappedPerspective`: B 관점은 `myType == bType`이고, `myAnswer`/`partnerAnswer`/`myGuess`가 B 기준이다. `hit`은 `myGuess == partnerAnswer`(둘 다 non-null), `match`는 둘 다 non-null일 때만 true다.
  - `allSkippedIsValid`: 모두 `null`이면 맞힘 0, `NONE`, 유형 `saver_joint`.
  - `InviteCodesTest`: `generatedCodesUseAlphabet`(1,000개), `normalizeAcceptsPrefixAndLowercase`(`"mrs-a7k2m9 "` → `"A7K2M9"`), `normalizeRejects`(`"A7K2M"`, `"A7K2M0"`, `"A7K2M9X"`, `""`).
  - `LightInputTest.fitsChecksLengthAndRange`: 길이 4나 값 4는 false, `null`은 true.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.light.domain.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces와 규칙 절대로 만든다. Spring·JPA import 금지(`ArchitectureTest`가 검사).
- [x] **Step 4: 통과 확인** — `./gradlew test --tests "com.mirisallim.light.domain.*" --tests "com.mirisallim.architecture.*"`. Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add pure Light result rules"`.

---

### Task 6: Light 스키마, 질문 API, 세션 생성, 참여자 인증 체인

**Files:**
- Create: `db/migration/V3__light.sql`, `light/persistence/*`, `light/application/{LightError,LightException,AuthenticatedParticipant,LightContent,LightProperties,LightAccess,ParticipantAuthenticator,LightSessionService,LightDomainConfig}.java`, `light/web/{LightQuestionController,LightSessionController}.java`, DTO, `light/web/security/*`, `src/main/resources/light/{questions-light-v1.json,copy-light-v1.json}`
- Modify: `application.yml`(`mirisallim.light.*`), `openapi.json`
- Test: `light/web/LightSessionIT.java`, `light/application/LightContentTest.java`

**Interfaces:**
- Consumes: Task 2 `TokenHasher`, `SecureTokens`, `ClientIpResolver`, `SecurityBaselineConfig.baselineHeaders`, `OriginCheckFilter`, `ProblemResponseWriter`. Task 3 `RateLimiter`. Task 5 도메인.
- Produces:
  - SQL `V3__light.sql`:
    - `light_sessions(id uuid pk, invite_code char(6) unique not null, question_set_version text not null, status text not null check (status in ('COLLECTING','READY')), created_at timestamptz not null, expires_at timestamptz not null, creator_key_hash text unique, ready_at timestamptz, cached_result jsonb, check ((status = 'READY') = (cached_result is not null)))`. `expires_at`에 인덱스를 둔다.
    - `light_participants(id uuid pk, session_id uuid not null references light_sessions on delete cascade, role char(1) not null check (role in ('A','B')), token_hash text unique not null, join_key_hash text, created_at timestamptz not null, completed_at timestamptz, last_nudged_at timestamptz, unique (session_id, role))`.
    - `light_answers(participant_id uuid references light_participants on delete cascade, question_index smallint, answer_value smallint check (answer_value between 0 and 3), guess_value smallint check (guess_value between 0 and 3), primary key (participant_id, question_index))`.
  - `LightSessionRepository.findByIdForUpdate(UUID)`: `@Lock(PESSIMISTIC_WRITE)`. `cached_result`는 `@JdbcTypeCode(SqlTypes.JSON)`로 `LightComparison`을 매핑한다.
  - `enum LightError implements ErrorCode`: `PARTICIPANT_UNAUTHORIZED`(401), `LIGHT_SESSION_NOT_FOUND`(404), `INVITATION_UNAVAILABLE`(404), `QUESTION_SET_NOT_FOUND`(404), `SELF_INVITATION`(409), `LIGHT_SLOT_TAKEN`(409), `INPUT_LOCKED`(409), `NUDGE_TARGET_UNAVAILABLE`(409), `SESSION_EXPIRED`(410), `NUDGE_RATE_LIMITED`(429). `LightException extends DomainException`, 생성자 `(ErrorCode)`.
  - `record AuthenticatedParticipant(UUID participantId, UUID sessionId, Role role)`.
  - `@Component LightContent`: 시작할 때 두 JSON을 읽는다. `Optional<QuestionSet> questions(String version)`, `LightQuestionLayout layout()`(id로 인덱스를 찾는다), 문구 조회 `typeCopy(ParticipantType)`, `tagline(TaglineTier)`, `topic(TopicKey)`, `questionText(String id)`, `optionLabel(String id, int index)`. 질문 JSON은 `apps/backend/config/light_questions.json`에서 `rep`만 뺀 사본이다. 문구 JSON은 `light_types.json`의 `axes`·`types`와, `light_result.py`의 태그라인 4개와 대화 주제 5개를 글자 그대로 옮긴다.
  - `@ConfigurationProperties("mirisallim.light") record LightProperties(Duration sessionTtl, boolean cookieSecure, RateLimitRule create, RateLimitRule invitePerCode, RateLimitRule invitePerIp)`. `application.yml`의 기본값은 `session-ttl: 7d`, `cookie-secure: true`, 그리고 `create` IP당 60분에 20회, `invitePerCode` (IP, 코드)당 10분에 5회, `invitePerIp` IP당 10분에 30회다.
  - `@Component LightAccess`: `LightSessionEntity requireOwnActive(AuthenticatedParticipant p, UUID pathSessionId, boolean lock)`. 세션 ID가 다르면 `LIGHT_SESSION_NOT_FOUND`, `expires_at <= now`면 `SESSION_EXPIRED`다. `lock`이 true면 `findByIdForUpdate`를 쓴다.
  - `ParticipantAuthenticator`: `Optional<AuthenticatedParticipant> authenticate(String rawToken)`(해시로 조회).
  - `LightSessionService`: `IssuedSession create(String idempotencyKey)`, `SessionSnapshot current(AuthenticatedParticipant)`. `record IssuedSession(SessionSnapshot session, String token)`, `record SessionSnapshot(UUID id, String inviteCode, Role myRole, boolean ready, Instant createdAt, Instant expiresAt)`.
    - 생성 규칙: 키가 없으면 `IDEMPOTENCY_KEY_REQUIRED`다. 같은 `creator_key_hash`의 미만료 세션이 있으면 A 토큰을 **새로 발급해 교체**하고 같은 세션을 돌려준다(ADR 0010). 초대 코드가 충돌하면 최대 5번 다시 만든다. 같은 키의 동시 생성으로 유니크 위반이 나면 `IDEMPOTENCY_IN_PROGRESS`다.
  - 보안(`light.web.security`):
    - `LightSecurityConfig`: `@Order(10)` 체인이다. `securityMatcher("/api/v1/light/**")`, stateless, CSRF와 logout 비활성, `baselineHeaders`, `OriginCheckFilter`, `ParticipantTokenFilter`를 둔다.
    - `GET /api/v1/light/questions`, `POST /api/v1/light/sessions`, `GET /api/v1/light/invitations/*`, `POST /api/v1/light/invitations/*/join`은 `permitAll`이고 나머지는 `authenticated`다.
    - 인증 실패는 401 `PARTICIPANT_UNAUTHORIZED` problem+json이다.
    - `ParticipantTokenFilter`는 `mrs_participant` 쿠키가 있으면 `ParticipantTokenAuthentication.unauthenticated(token)`을 `ParticipantTokenAuthenticationProvider`로 인증해 `SecurityContext`에 넣는다. 실패해도 응답을 끊지 않는다(permitAll 경로가 그대로 동작해야 한다). 인증된 principal은 `AuthenticatedParticipant`다.
  - `ParticipantCookies`: `ResponseCookie issue(String token, Instant expiresAt)`. 이름 `mrs_participant`, `HttpOnly`, `Secure`(=`cookieSecure`), `SameSite=Lax`, `Path=/api/v1/light`, `Max-Age`는 만료까지 남은 초다.
  - 컨트롤러: `GET /questions`(version 기본값 `light-v1`), `POST /sessions`(201, `Set-Cookie`, `RateLimiter`의 `create` 규칙을 IP로 먼저 적용), `GET /me/session`. principal 파라미터에는 `@AuthenticationPrincipal @Parameter(hidden = true)`를 붙인다.

- [x] **Step 1: 실패하는 테스트 작성**
  - `LightContentTest`: `layoutFindsIndexesById`(2와 4), `everyTypeTaglineTopicHasCopy`(4유형, 4단계, 5주제 모두 빈 문자열이 아님), `questionsHaveFourOptionsAndNoRep`.
  - `LightSessionIT`(MockMvc, Origin `http://localhost:5173`, `MutableClockConfig`):
    - `questionsArePublic`: 200, `questions` 5개, 첫 id가 `monthly_income`이다. `version=nope`이면 404 `QUESTION_SET_NOT_FOUND`.
    - `createIssuesCookieAndSession`: 201, `myRole == "A"`, `status == "collecting"`, `invitationCode`가 6자다. `Set-Cookie`에 `mrs_participant=`, `HttpOnly`, `Secure`, `SameSite=Lax`, `Path=/api/v1/light`가 있다. DB의 `token_hash`는 쿠키 값과 다르다.
    - `createRequiresIdempotencyKey`: 400 `IDEMPOTENCY_KEY_REQUIRED`.
    - `createReplayReturnsSameSessionWithNewToken`: 같은 키로 두 번 부르면 같은 `id`이고 쿠키 값은 다르다. 첫 쿠키로 `GET /me/session`을 부르면 401이다(교체됨).
    - `meSessionRequiresCookie`: 쿠키 없이, 또는 엉터리 쿠키면 401 `PARTICIPANT_UNAUTHORIZED`다.
    - `expiredSessionIs410`: 시계를 7일 1초 앞으로 옮기면 `GET /me/session`이 410 `SESSION_EXPIRED`다.
    - `createWithoutOriginIs403`: 403 `FORBIDDEN_ORIGIN`.
    - `createIsRateLimitedPerIp`: 같은 IP의 21번째 생성이 429 `RATE_LIMITED`다.
    - `unknownLightPathWithCookieIs404`: `GET /api/v1/light/nope`가 404 `NOT_FOUND`이고, 쿠키 없이는 401이다.
    - `responsesCarryNoStore`.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.light.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces대로 만든다. JSON 두 개는 원본 파일에서 복사한다.
- [x] **Step 4: 통과 확인** — `./gradlew test -Dopenapi.update=true`, 이어서 `./gradlew test`. Expected: 전부 PASS, `openapi.json`에 세 경로가 생긴다.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add Light session creation and participant cookie chain"`.

---

### Task 7: 초대 조회와 참여

**Files:**
- Create: `light/application/LightInvitationService.java`, `light/web/LightInvitationController.java`
- Modify: `openapi.json`
- Test: `light/web/LightInvitationIT.java`

**Interfaces:**
- Consumes: Task 6 전부, Task 3 `RateLimiter`.
- Produces:
  - `LightInvitationService`:
    - `InvitationSnapshot lookup(String rawCode)`(`record InvitationSnapshot(Instant expiresAt)`).
    - `IssuedSession join(String rawCode, String idempotencyKey, Optional<AuthenticatedParticipant> current)`.
  - 공통 규칙(조회와 참여): 컨트롤러가 **서비스 호출 전에** `invitePerIp`(키: IP)와 `invitePerCode`(키: IP + `InviteCodes.normalize` 결과, 형식이 틀리면 원문)를 적용한다. 정규화된 값을 써야 `mrs-`·소문자 변형으로 코드별 한도를 우회하지 못한다. 코드 형식이 틀림, 없음, 만료, B가 이미 있음은 모두 404 `INVITATION_UNAVAILABLE`로, 응답 본문이 같다.
  - 참여 규칙(순서대로):
    1. `current`가 같은 세션의 A면 409 `SELF_INVITATION`이다(쿠키를 건드리지 않는다).
    2. `current`가 같은 세션의 B면 토큰 교체 없이 그 세션을 돌려준다.
    3. B가 이미 있고 그 `join_key_hash`가 이번 키의 해시와 같으면 B 토큰을 새로 발급해 돌려준다(ADR 0010).
    4. B가 이미 있으면 404다.
    5. B 행을 넣는다. `(session_id, role)` 유니크 위반은 409 `LIGHT_SLOT_TAKEN`이다(§9). 위반을 트랜잭션 밖에서 잡도록, 넣기는 `saveAndFlush`로 하고 서비스 호출부에서 `DataIntegrityViolationException`을 변환한다.

- [x] **Step 1: 실패하는 테스트 작성** — `LightInvitationIT`:
  - `lookupShowsLightInvitation`: 200, `mode == "light"`, `duration == "3분"`, `expiresAt`가 있다. `MRS-` 접두사와 소문자도 받는다.
  - `unknownExpiredAndTakenLookLikeTheSame404`: 없는 코드, 만료(시계 이동), B가 참여한 코드가 모두 404이고, `timestamp`를 뺀 본문이 서로 같다.
  - `joinIssuesRoleBCookie`: 200, `myRole == "B"`, B 쿠키로 `GET /me/session`이 같은 `id`다.
  - `creatorJoiningOwnInvitationIs409AndKeepsCookie`: A 쿠키로 참여하면 409 `SELF_INVITATION`이고, `Set-Cookie`가 없고, A 쿠키가 계속 유효하다.
  - `joinReplayWithSameKeyReissuesToken`: 쿠키 없이 같은 키로 두 번 참여하면 둘 다 200이고 같은 세션이다. 다른 키로 세 번째 참여하면 404다.
  - `concurrentJoinHasOneWinner`: 스레드 2개가 동시에 참여(키는 서로 다름)하면 200 하나, 409 `LIGHT_SLOT_TAKEN` 하나이고 B 행은 1개다. 이것을 10번 반복한다.
  - `failedAttemptsAreRateLimitedPerCode`: 같은 IP에서 없는 코드 `ZZZZZZ`로 5번 404를 받은 뒤 6번째는 429 `RATE_LIMITED`다.
  - `enumerationIsRateLimitedPerIp`: 같은 IP에서 서로 다른 코드 30개를 시도한 뒤 31번째는 429다.
  - `responsesNeverEchoTheCode`: 404·429 본문에 코드 문자열이 없다.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.light.web.LightInvitationIT"`. Expected: FAIL.
- [x] **Step 3: 구현** — Interfaces대로 만든다.
- [x] **Step 4: 통과 확인** — `./gradlew test -Dopenapi.update=true`, 이어서 `./gradlew test`. Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add Light invitation lookup and join"`.

---

### Task 8: 입력 자동 저장과 제출(동시 제출 직렬화)

**Files:**
- Create: `light/application/LightInputService.java`, `light/web/LightInputController.java`
- Modify: `light/application/LightDomainConfig.java`(`@Bean LightResultCalculator`), `openapi.json`
- Test: `light/web/LightInputIT.java`, `light/application/LightSubmitConcurrencyIT.java`

**Interfaces:**
- Consumes: Task 6 `LightAccess`, `LightContent.layout()`, Task 5 `LightResultCalculator`, `LightInput`, Task 4 `IdempotencyService`.
- Produces:
  - `LightInputService`:
    - `LightInput get(AuthenticatedParticipant p, UUID sessionId)`: 저장된 적이 없으면 `LightInput.empty(layout.questionCount())`다.
    - `LightInput save(AuthenticatedParticipant p, UUID sessionId, LightInput input)`: **세션 행 락**을 잡는다. 이미 제출했으면 409 `INPUT_LOCKED`다. `fits(layout.questionCount(), layout.optionCount())`가 거짓이면 422 `VALIDATION_FAILED`다. 모든 문항 행을 통째로 덮어쓴다(같은 입력을 반복해도 결과가 같다).
    - `Instant submit(AuthenticatedParticipant p, UUID sessionId)`: 세션 행 락을 잡는다. 이미 제출했으면 저장된 `completed_at`을 돌려준다. 아니면 `completed_at = now`로 둔다. 그 결과 두 참여자가 모두 제출 상태면, 이 트랜잭션이 `calculator.calculate(layout, A입력, B입력)`을 한 번 호출해 `cached_result`를 저장하고 `status = READY`, `ready_at = now`로 바꾼다.
  - 컨트롤러: `GET/PATCH /sessions/{id}/me/input`, `POST /sessions/{id}/me/submit`. 제출은 `IdempotencyService.execute(participantId 문자열, "light.submit", 키, "", SubmitResponse.class, ...)`로 감싼다.

- [x] **Step 1: 실패하는 테스트 작성**
  - `LightInputIT`:
    - `newInputIsFiveNulls`.
    - `patchReplacesWholeInputAndIsRepeatable`: 같은 PATCH를 두 번 보내도 응답이 같고, GET이 그 값을 돌려준다.
    - `wrongLengthOrRangeIs422`: 길이 4, 값 4, 값 -1이 모두 422이고, 본문에 보낸 값이 없다.
    - `patchAfterSubmitIs409AndKeepsSubmittedAnswers`: 제출 후 다른 답으로 PATCH하면 409 `INPUT_LOCKED`이고, GET은 제출 당시 값이다.
    - `submitTwiceReturnsSameCompletedAt`: 시계를 옮겨 다시 제출해도 같은 `completedAt`이다.
    - `cannotReadOrWriteOtherSession`: 세션 X의 쿠키로 세션 Y의 경로를 부르면 GET·PATCH·제출 모두 404 `LIGHT_SESSION_NOT_FOUND`다.
    - `expiredSessionRejectsWrites`: 만료 후 PATCH와 제출이 410이다.
    - `submitWithoutPartnerStaysCollecting`: A만 제출하면 세션은 `COLLECTING`이다.
  - `LightSubmitConcurrencyIT`(`@MockitoSpyBean LightResultCalculator`): 세션 10개 각각에서 A·B가 `CountDownLatch`로 동시에 제출한다. 모든 세션이 `READY`이고 `cached_result`가 있다. `calculate`는 정확히 10회 호출된다. 각 세션의 두 `completed_at`이 모두 non-null이다.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.light.*Input*" --tests "com.mirisallim.light.*Concurrency*"`. Expected: FAIL.
- [x] **Step 3: 구현** — Interfaces대로 만든다.
- [x] **Step 4: 통과 확인** — `./gradlew test -Dopenapi.update=true`, 이어서 `./gradlew test`. Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add Light autosave and serialized submit"`.

---

### Task 9: 상태, 알림, 결과 공개 게이트

**Files:**
- Create: `light/application/{LightStatusService,LightResultService}.java`, `light/web/{LightStatusController,LightResultController}.java`, 결과 DTO
- Modify: `openapi.json`
- Test: `light/web/LightStatusIT.java`, `light/web/LightResultIT.java`

**Interfaces:**
- Consumes: Task 6 `LightAccess`, `LightContent`, Task 5 `LightComparison.forViewer`, Task 4 `IdempotencyService`.
- Produces:
  - `LightStatusService`:
    - `StatusSnapshot status(p, sessionId)`(`record StatusSnapshot(boolean meCompleted, boolean partnerJoined, boolean partnerCompleted, Instant partnerNudgedAt, Instant expiresAt)`).
    - `void nudge(p, sessionId)`: 상대가 없거나 이미 제출했으면 409 `NUDGE_TARGET_UNAVAILABLE`다. 그 밖에는 `UPDATE light_participants SET last_nudged_at = :now WHERE id = :sender AND (last_nudged_at IS NULL OR last_nudged_at <= :now - interval '24 hours')`를 실행하고, 갱신된 행이 0개면 429 `NUDGE_RATE_LIMITED`다.
  - `LightResultService.result(p, sessionId)`: `READY`가 아니면 `Waiting(partnerCompleted)`, `READY`면 `ViewerResult`를 돌려준다. 컨트롤러가 `LightContent`로 문구를 입혀 `ReadyResultResponse`를 만든다.
  - 알림 컨트롤러는 `IdempotencyService.execute(participantId, "light.nudge", 키, "", NudgeResponse.class, ...)`로 감싼다.

- [x] **Step 1: 실패하는 테스트 작성**
  - `LightStatusIT`:
    - `statusTracksJoinAndCompletion`: 생성 직후 A는 `partnerJoined=false`, B가 참여하면 true, B가 제출하면 `partnerCompleted=true`, A 쪽 `meCompleted=false`.
    - `nudgeBeforePartnerJoinsIs409`.
    - `nudgeShowsOnPartnerStatusAndIsLimitedPer24h`: A가 알림을 보내면 200이고, B의 `partnerNudgedAt`이 지금 시각이다. 23시간 뒤 다시 보내면 429, 24시간 뒤에는 200이다.
    - `nudgeReplayWithSameKeyReturns200`: 같은 키로 즉시 다시 보내면 429가 아니라 200이다.
    - `nudgeToCompletedPartnerIs409`.
  - `LightResultIT`:
    - `waitingResponseHasExactlyTwoFields`: A만 제출했을 때 A와 B 모두 응답 JSON의 키 집합이 정확히 `{status, partnerCompleted}`이고 `status == "waiting"`이다.
    - `noPartnerDataLeaksBeforeReady`: B가 고유한 답(예: `spending_style=0`, 라벨 `현재 삶과 소비 우선`)을 저장하고 제출하기 전에는, A가 받는 status·result·me/input 응답 문자열 어디에도 그 라벨과 B의 유형 이름이 없다.
    - `readyResultIsProjectedPerViewer`: 양측 제출 후 A와 B 모두 `status == "ready"`다. A의 `myType.typeCode`는 B의 `partnerType.typeCode`와 같다. `mutualHitCount`, `tagline`, `discussionTopics`는 둘이 같다. `questions`는 2개(`spending_style`, `shared_expense`)이고 `isHit`은 각자 관점이다. 문구(`typeName`, `tagline`)는 원본 파일의 문장과 같다.
    - `expiredResultIs410`.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.light.web.LightStatusIT" --tests "com.mirisallim.light.web.LightResultIT"`. Expected: FAIL.
- [x] **Step 3: 구현** — Interfaces대로 만든다. `LightResultResponse`는 `@Schema(oneOf = {WaitingResultResponse.class, ReadyResultResponse.class}, discriminatorProperty = "status")`이고, 생성된 `openapi.json`에 `oneOf`가 있는지 확인한다.
- [x] **Step 4: 통과 확인** — `./gradlew test -Dopenapi.update=true`, 이어서 `./gradlew test`. Expected: PASS.
- [x] **Step 5: Commit** — `git commit -m "feat(api): add Light status, nudge and result gate"`.

---

### Task 10: 만료 정리, 문서, 최종 검증

**Files:**
- Create: `common/cleanup/{SchedulingConfig,CommonCleanupJob}.java`, `light/application/LightCleanupJob.java`, `docs/adr/0009-light-rules-follow-current-screens.md`, `docs/adr/0010-replay-by-reissuing-token.md`
- Modify: `application.yml`(`mirisallim.cleanup.enabled: true`, `cron: "0 17 * * * *"`), `docs/adr/README.md`(색인), `apps/backend-spring/README.md`(환경 변수 `TOKEN_PEPPER`, `TRUSTED_PROXIES`, Light 엔드포인트 표), `docs/superpowers/specs/2026-12-05-spring-backend-design.md` §15 "Light 규칙의 출처"
- Test: `common/cleanup/CleanupJobIT.java`

**Interfaces:**
- Produces:
  - `SchedulingConfig`: `@EnableScheduling`, `@ConditionalOnProperty(name = "mirisallim.cleanup.enabled", havingValue = "true")`.
  - `CommonCleanupJob.purge()`: `rate_limit_counters`에서 `window_start < now - 1 day`인 행과, `idempotency_records`에서 `expires_at <= now`인 행을 지운다.
  - `LightCleanupJob.purge()`: `DELETE FROM light_sessions WHERE expires_at <= :now`(참여자와 답은 cascade로 지워진다).
  - 두 job 모두 `@Scheduled(cron = "${mirisallim.cleanup.cron}")`이고, 지운 행 수만 로그에 남긴다.

- [x] **Step 1: 실패하는 테스트 작성** — `CleanupJobIT`:
  - `purgesExpiredLightSessionsWithChildren`: 만료 세션 1개와 유효 세션 1개를 두고 시계를 옮긴 뒤 `purge()`를 부르면, 만료 세션과 그 참여자·답 행만 사라진다.
  - `purgesOldCountersAndExpiredIdempotencyRecords`.
  - `schedulingIsOffInTests`: 컨텍스트에 `SchedulingConfig` 빈이 없다.
- [x] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.cleanup.*"`. Expected: 컴파일 오류.
- [x] **Step 3: 구현** — Interfaces대로 만든다.
- [x] **Step 4: 문서**
  - 진행 메모(2026-12-06): ADR 0009·0010과 §15 수정은 Task 4 직후 앞당겨 커밋했다. Task 3·4의 결정을 ADR 0011·0012로 남기려면 `AdrFormatTest`의 번호 연속 규칙 때문에 0009·0010이 먼저 있어야 했다. 이 Step에서는 README만 갱신한다.
  - ADR 0009: 배경(§15와 실제 화면이 다르다), 결정(화면 규칙을 따른다, `null` 기본값 포함), 대안(제품 스펙 §9로 바꾸고 화면도 바꾼다), 결과(화면 무변경, 제품 스펙 §9와는 어긋나 기록이 필요함).
  - ADR 0010: 생성·참여 재시도는 저장된 응답을 재생하는 대신 토큰을 새로 발급해 교체한다. 이유는 평문 토큰을 저장하지 않기 때문이다. 비용은 멱등성 키를 알면 좌석을 가져갈 수 있다는 것이고, 키는 클라이언트의 무작위 UUID이고 해시로만 저장한다.
  - 둘 다 상태는 `제안됨`으로 두고, 사용자가 PR에서 승인한다. 색인에 추가한다.
  - 설계 문서 §15 "Light 규칙의 출처" 문단을 "현재 화면 규칙을 따른다. ADR 0009와 2-1 계획의 'Light 결과 규칙' 절 참고"로 바꾼다.
  - README를 갱신한다.
- [x] **Step 5: 최종 검증** — `./gradlew clean spotlessCheck build`. Expected: BUILD SUCCESSFUL. `AdrFormatTest`와 `OpenApiContractIT`가 포함된다. 그다음 `git grep -n "mrs_participant=" -- src/main`이 쿠키 이름 상수 외에 토큰 값을 로그로 남기는 곳이 없음을 눈으로 확인한다.
- [x] **Step 6: Commit** — `git add apps/backend-spring docs/adr docs/superpowers/specs/2026-12-05-spring-backend-design.md` 후 `git commit -m "feat(api): purge expired Light data and document Light decisions"`. 문서만 따로 커밋해도 된다(`docs:`).
- [ ] **Step 7: PR** — 사용자 확인 후 push하고 `gh pr create --base develop`. 본문에 `Closes #<이슈번호>`, 범위(2-1만, 2-2·2-3은 후속), 알려진 한계(프론트는 아직 이전 백엔드를 호출함)를 쓴다.
