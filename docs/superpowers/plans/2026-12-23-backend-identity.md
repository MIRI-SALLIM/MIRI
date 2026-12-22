# 미리살림 백엔드 2-2단계(identity) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `apps/backend-spring`에 카카오 로그인, 즉시 폐기할 수 있는 서버 세션, 계정 API(`me`, `providers`, `logout`)를 만들어 3단계 Deep이 로그인한 사용자를 식별할 수 있게 한다.

**Architecture:** OAuth 프로토콜 처리는 Spring Security `oauth2Login`에 맡기고, 로그인 시도 상태와 인증 세션 저장만 PostgreSQL로 직접 만든다. `/api/v1/auth/**`와 `/api/v1/deep/**`는 Light 체인과 분리된 사용자 체인이 `mrs_account` 쿠키로 인증한다. `web`은 `application`만 부르고, `application`이 `persistence`를 쓴다.

**Tech Stack:** Java 21, Spring Boot 4.2.0, Spring Security 7.2.0, Spring Data JPA, `JdbcClient`, PostgreSQL 16, Flyway, JUnit 5, AssertJ, Testcontainers, WireMock 3.13.3.

**Spec:** `docs/superpowers/specs/2026-12-05-spring-backend-design.md` (§7~§13, §15). 관련 ADR은 0003, 0008, 0011, 0013. 이슈는 #125이며 이 계획이 원본이다.

## Global Constraints

- 1단계와 2-1 계획의 Global Constraints를 따른다: Flyway SQL이 스키마 원본(`ddl-auto=validate`), problem+json 오류, `Clock` 주입(직접 `Instant.now()` 금지), 프로세스 메모리 상태 금지, 모든 응답 `Cache-Control: no-store`.
- `apps/frontend`, `apps/backend`, 루트 `package-lock.json`은 수정하지 않는다.
- 의존 규칙(ArchUnit): `identity..domain..`은 Spring·JPA를 import하지 않는다. `..web..`은 `..persistence..`를 import하지 않는다. `light`는 `identity`를, `common`은 기능 패키지를 import하지 않는다.
- 사용자 체인의 필터와 인증 공급자는 빈으로 등록하지 않는다(ADR 0013).
- 원문 토큰, state, 브라우저 토큰은 DB에 저장하지 않는다. `TokenHasher` 다이제스트만 저장한다.
- 인가 코드, state, 토큰, 쿠키, client secret, 카카오 응답 본문은 로그와 오류 응답에 남기지 않는다. Spring의 OAuth 예외 메시지에는 카카오 응답이 섞일 수 있으므로 메시지를 기록하지 않는다.
- 카카오 access·refresh 토큰은 저장하지 않는다.
- 통합 테스트는 이름이 `IT`로 끝나고 `@Import({PostgresContainerConfig.class, MutableClockConfig.class})`를 쓴다. 속도 제한 카운터는 테스트 사이에 남으므로 테스트마다 다른 `remoteAddr`를 쓴다.
- 명령은 `apps/backend-spring`에서 Git Bash로 실행한다. 커밋 전에 `./gradlew spotlessApply`를 실행하고, 경로를 명시해 stage한다. 커밋 스코프는 `api`, 문서는 `docs:`다.

## Review Focus

1. **카카오 동의 화면에서 취소하면** JSON 오류가 아니라 `/login?error=LOGIN_CANCELLED`로 돌아온다. (Task 5)
2. **두 탭에서 로그인을 시작하면** 나중 탭은 성공하고, 먼저 연 탭은 `LOGIN_RESTART_REQUIRED`로 안내된다. (Task 5)
3. **닉네임이나 사진 제공에 동의하지 않은 사용자, 32비트를 넘는 카카오 ID**도 로그인된다. (Task 5)
4. **프록시 뒤에서 Host가 달라도** `redirect_uri`는 항상 `PUBLIC_APP_ORIGIN` 기준이다. (Task 4)
5. **카카오가 200을 주면서 `id`가 없거나 본문이 깨진 경우** 500이 아니라 `/login?error=`로 안내된다. (Task 5)

## API 요약

| 메서드 | 경로 | 인증 | 결과 |
|---|---|---|---|
| GET | `/api/v1/auth/kakao/start?returnTo=` | 없음 | 302 카카오. 비활성이면 404 `NOT_FOUND` |
| GET | `/api/v1/auth/kakao/callback` | state + 브라우저 쿠키 | 302 `returnTo` 또는 302 `/login?error=<코드>` |
| GET | `/api/v1/auth/me` | 계정 쿠키 | 200 `AccountResponse`, 401 `AUTH_REQUIRED` |
| GET | `/api/v1/auth/providers` | 없음 | 200 `ProvidersResponse` |
| POST | `/api/v1/auth/logout` | 없음(Origin 검사) | 204. 쿠키가 없거나 만료돼도 204 |

- `AccountResponse(UUID userId, String displayName, String profileImageUrl)`: 값이 없는 표시 정보는 JSON에서 뺀다.
- `ProvidersResponse(boolean kakao)`.
- 실패 코드: `LOGIN_CANCELLED`, `LOGIN_RESTART_REQUIRED`, `PROVIDER_UNAVAILABLE`, `RATE_LIMITED`.
- 실패 이동 주소에는 challenge를 소비해 `returnTo`를 알고, 그 값이 `/`가 아닐 때만 `&returnTo=<인코딩 값>`을 붙인다.

| 쿠키 | 경로 | 수명 | 속성 |
|---|---|---|---|
| `mrs_account` | `/api/v1` | 발급 후 7일 고정 | HttpOnly, Secure, SameSite=Lax |
| `mrs_oauth_browser` | `/api/v1/auth/kakao` | 10분 | 같음 |

## File Structure

```text
src/main/java/com/mirisallim/identity/
├─ domain/       ReturnToPolicy
├─ application/  IdentityConfig, IdentityProperties, IdentityError, AuthenticatedUser, KakaoProfile,
│                IssuedLogin, UserSessionService, LoginChallenge, LoginChallengeService, IdentityCleanupJob
├─ persistence/  UserEntity, AuthSessionEntity, AuthSessionRepository, UserStore, LoginChallengeStore
└─ web/          AccountController, AccountResponse, ProvidersResponse
   └─ security/  UserSecurityConfig, AccountCookies, AccountTokenFilter, AccountTokenAuthentication,
                 AccountTokenAuthenticationProvider, KakaoClientConfig, KakaoAuthorizationRequestResolver,
                 DbAuthorizationRequestRepository, DiscardingAuthorizedClientRepository, KakaoUserService,
                 LoginFailure, LoginRedirects, LoginSuccessHandler, LoginFailureHandler, LoginRateLimitFilter
src/main/resources/db/migration/V4__identity.sql
```

---

### Task 0: 사전 준비

- [x] **Step 1: 이슈와 브랜치**: 이슈 #125, `develop`(`84624fc`)에서 `feature/125-backend-identity`.
- [x] **Step 2: 계획 커밋**: `git add docs/superpowers/plans/2026-12-23-backend-identity.md && git commit -m "docs: add identity backend plan"`.
- [ ] **Step 3: 도구 확인**: `java -version`이 21, `docker info`가 성공한다.
- [ ] **Step 4: 기준 빌드**: `./gradlew build`. Expected: BUILD SUCCESSFUL. 실패하면 Task 1을 시작하지 않고 원인을 보고한다.

---

### Task 1: 스키마와 의존성

**Files:**
- Create: `src/main/resources/db/migration/V4__identity.sql`, `identity/persistence/{UserEntity,AuthSessionEntity,AuthSessionRepository}.java`
- Modify: `build.gradle.kts`
- Test: `src/test/java/com/mirisallim/identity/persistence/IdentitySchemaIT.java`

**Interfaces:**
- Produces:
  - `UserEntity`: `UUID id`, `String provider`, `String providerUserId`, `String displayName`, `String profileImageUrl`, `Instant createdAt`와 getter. 쓰기는 Task 2의 `UserStore`가 한다.
  - `AuthSessionEntity(String tokenHash, UUID userId, Instant issuedAt, Instant expiresAt)`: `tokenHash`가 `@Id`.
  - `AuthSessionRepository extends JpaRepository<AuthSessionEntity, String>`.
- 의존성: `implementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")`, `testImplementation("org.wiremock:wiremock-standalone:3.13.3")`.

- [ ] **Step 1: 실패하는 테스트 작성**: `IdentitySchemaIT`
  - `sameProviderAccountCannotBeStoredTwice`: 같은 `(kakao, 1)` 두 번째 INSERT가 `DuplicateKeyException`.
  - `deletingUserRemovesSessions`: 사용자를 지우면 그 사용자의 `auth_sessions`는 0행, 다른 사용자의 행은 유지.
  - `unknownProviderIsRejected`: `provider='naver'`가 `DataIntegrityViolationException`.
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "com.mirisallim.identity.persistence.*"`. Expected: `users` 테이블이 없어 FAIL.
- [ ] **Step 3: 스키마와 엔티티 구현**

```sql
CREATE TABLE users (
    id                uuid        PRIMARY KEY,
    provider          text        NOT NULL CHECK (provider IN ('kakao')),
    provider_user_id  text        NOT NULL,
    display_name      text,
    profile_image_url text,
    created_at        timestamptz NOT NULL,
    UNIQUE (provider, provider_user_id)
);

CREATE TABLE auth_sessions (
    token_hash text        PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users ON DELETE CASCADE,
    issued_at  timestamptz NOT NULL,
    expires_at timestamptz NOT NULL
);

CREATE INDEX auth_sessions_user_id_idx ON auth_sessions (user_id);
CREATE INDEX auth_sessions_expires_at_idx ON auth_sessions (expires_at);

CREATE TABLE oauth_challenges (
    state_hash    text        PRIMARY KEY,
    browser_hash  text        NOT NULL,
    code_verifier text        NOT NULL,
    return_to     text        NOT NULL,
    expires_at    timestamptz NOT NULL
);

CREATE INDEX oauth_challenges_expires_at_idx ON oauth_challenges (expires_at);
```

- [ ] **Step 4: 통과 확인**: `./gradlew test`. Expected: 전부 PASS. OAuth 의존성을 넣어도 기존 보안·Light 테스트가 그대로 통과한다.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): add identity schema"`

---

### Task 2: 사용자와 인증 세션

**Files:**
- Create: `identity/application/{IdentityConfig,IdentityProperties,IdentityError,AuthenticatedUser,KakaoProfile,IssuedLogin,UserSessionService}.java`, `identity/persistence/UserStore.java`
- Modify: `src/main/resources/application.yml`, `src/test/resources/config/application.yml`
- Test: `identity/application/{IdentityPropertiesTest,UserSessionServiceIT}.java`

**Interfaces:**
- Consumes: `TokenHasher.hash(String)`, `SecureTokens.newToken()`, `Clock`, `RateLimitRule`, Task 1의 엔티티와 리포지토리.
- Produces:
  - `record KakaoProfile(String providerUserId, @Nullable String displayName, @Nullable String profileImageUrl)`
  - `record IssuedLogin(String token, Instant expiresAt)`, `record AuthenticatedUser(UUID userId, @Nullable String displayName, @Nullable String profileImageUrl)`
  - `UserSessionService`: `IssuedLogin login(KakaoProfile)`, `Optional<AuthenticatedUser> authenticate(String rawToken)`, `void logout(String rawToken)`
  - `UserStore`: `UUID upsertKakao(UUID newId, String providerUserId, @Nullable String displayName, @Nullable String profileImageUrl, Instant now)`. `INSERT ... ON CONFLICT (provider, provider_user_id) DO UPDATE SET display_name, profile_image_url ... RETURNING id`를 `JdbcClient`로 실행한다.
  - `IdentityError.AUTH_REQUIRED`(401, "로그인이 필요합니다."): `LightError`와 같은 형태의 `ErrorCode`.
  - `IdentityProperties`(`mirisallim.identity`): `String publicAppOrigin`, `Duration sessionTtl`, `Duration challengeTtl`, `boolean cookieSecure`, `RateLimitRule loginStart`, `RateLimitRule loginCallback`, `Kakao kakao`. `Kakao(boolean enabled, String clientId, String clientSecret, String authorizationUri, String tokenUri, String userInfoUri, Duration timeout)`.
- `kakao.enabled=true`이면 `clientId`, `clientSecret`이 비지 않아야 하고, `publicAppOrigin`은 경로·쿼리·끝 슬래시가 없는 `http(s)://host[:port]`여야 한다. 아니면 생성자에서 `IllegalStateException`을 던지되 메시지에는 환경 변수 이름만 쓴다. `Kakao.toString()`은 `clientSecret`을 가린다.

```yaml
mirisallim:
  identity:
    public-app-origin: ${PUBLIC_APP_ORIGIN:}
    session-ttl: 7d
    challenge-ttl: 10m
    cookie-secure: true
    login-start: { name: auth.login.start, limit: 20, window: 10m }
    login-callback: { name: auth.login.callback, limit: 40, window: 10m }
    kakao:
      enabled: ${KAKAO_LOGIN_ENABLED:false}
      client-id: ${KAKAO_REST_API_KEY:}
      client-secret: ${KAKAO_CLIENT_SECRET:}
      authorization-uri: https://kauth.kakao.com/oauth/authorize
      token-uri: https://kauth.kakao.com/oauth/token
      user-info-uri: https://kapi.kakao.com/v2/user/me
      timeout: 5s
```

- [ ] **Step 1: 실패하는 테스트 작성**
  - `IdentityPropertiesTest`: `disabledKakaoNeedsNoCredentials`, `enabledKakaoWithoutSecretFailsFast`, `originWithPathOrTrailingSlashFailsFast`, `toStringHidesClientSecret`.
  - `UserSessionServiceIT`:
    - `loginIssuesTokenStoredOnlyAsDigest`: 토큰은 43자, `auth_sessions.token_hash`는 `tokenHasher.hash(token)`과 같고 원문은 없다. `expiresAt`은 `START + 7일`.
    - `secondLoginKeepsUserAndUpdatesProfile`: 사용자 ID는 같고 닉네임은 새 값, 세션은 2행.
    - `concurrentFirstLoginsCreateOneUser`: 같은 ID로 스레드 10개를 `CountDownLatch`로 동시에 시작하면 모두 성공하고 `users` 1행, 세션 10행.
    - `sessionEndsExactlyAtExpiry`: 만료 1초 전에는 인증되고, 만료 시각에는 비어 있다.
    - `logoutRevokesOnlyThatSession`: 다른 기기의 토큰은 계속 유효하다. 같은 토큰으로 두 번 로그아웃해도 예외가 없다.
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "com.mirisallim.identity.application.*"`. Expected: 컴파일 오류.
- [ ] **Step 3: 구현**: `login`은 `@Transactional`이며 upsert와 세션 저장을 한 트랜잭션에서 한다. `authenticate`는 `expires_at > now`인 세션을 사용자와 조인해 한 번의 쿼리로 읽는다. 테스트 설정은 `kakao.enabled: false`를 명시한다.
- [ ] **Step 4: 통과 확인**: `./gradlew test`. Expected: 전부 PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): add users and revocable auth sessions"`

---

### Task 3: 사용자 보안 체인과 계정 API

**Files:**
- Create: `identity/web/{AccountController,AccountResponse,ProvidersResponse}.java`, `identity/web/security/{UserSecurityConfig,AccountCookies,AccountTokenFilter,AccountTokenAuthentication,AccountTokenAuthenticationProvider}.java`
- Modify: `openapi.json`(생성)
- Test: `identity/web/AccountIT.java`

**Interfaces:**
- Consumes: `UserSessionService`, `IdentityProperties`, `OriginCheckFilter`, `ProblemResponseWriter`, `SecurityBaselineConfig.baselineHeaders`.
- Produces:
  - `AccountCookies`: `static final String NAME = "mrs_account"`, `ResponseCookie issue(String token, Instant expiresAt)`, `ResponseCookie clear()`(같은 경로·속성, `Max-Age=0`).
  - `UserSecurityConfig.userFilterChain`: `@Order(20)`, matcher `/api/v1/auth/**`, `/api/v1/deep/**`. 인증 주체는 `AuthenticatedUser`.
- 체인 구성은 `LightSecurityConfig`를 따른다. 공개 경로는 `GET /api/v1/auth/providers`, `POST /api/v1/auth/logout`, `GET /api/v1/auth/kakao/start`, `GET /api/v1/auth/kakao/callback`이고 나머지는 인증이 필요하다. 카카오가 꺼져 있으면 start·callback은 처리할 필터가 없어 MVC의 404 `NOT_FOUND`가 된다.

- [ ] **Step 1: 실패하는 테스트 작성**: `AccountIT`
  - `meReturnsLoggedInUser`, `meOmitsMissingProfileFields`.
  - `meWithoutCookieReturns401`, `meWithForgedCookieReturns401`, `meWithExpiredSessionReturns401`: 모두 `$.code == "AUTH_REQUIRED"`, problem+json.
  - `logoutRevokesSessionAndClearsCookie`: 204, `Max-Age=0`, 같은 쿠키로 `/me`는 401.
  - `logoutWithoutSessionStillReturns204`.
  - `logoutFromForeignOriginIsRejected`: 403 `FORBIDDEN_ORIGIN`, 세션은 살아 있다.
  - `providersReportsKakaoDisabled`: `{"kakao": false}`. `kakaoStartIsNotFoundWhenDisabled`: 404.
  - `participantTokenCannotReachUserApi`, `accountTokenCannotReachLightApi`: 한쪽의 실제 토큰을 상대 쿠키 이름에 넣어도 401.
  - `deepPathsRequireLogin`: 쿠키 없이 `GET /api/v1/deep/anything`은 401.
  - `responsesAreNotStored`: `/me` 응답의 `Cache-Control`에 `no-store`.
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "com.mirisallim.identity.web.AccountIT"`. Expected: 컴파일 오류 또는 403으로 FAIL.
- [ ] **Step 3: 구현**: 필터와 공급자는 체인 메서드 안에서 `new`로 만든다. 로그아웃 컨트롤러는 쿠키 값을 읽어 `UserSessionService.logout`에 넘긴다.
- [ ] **Step 4: 계약 갱신과 통과 확인**: `./gradlew test -Dopenapi.update=true` 후 `./gradlew test`. Expected: 전부 PASS, `openapi.json` 차이는 세 경로와 두 응답 스키마뿐이다.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): add user security chain and account endpoints"`

---

### Task 4: 로그인 시작

**Files:**
- Create: `identity/domain/ReturnToPolicy.java`, `identity/application/{LoginChallenge,LoginChallengeService}.java`, `identity/persistence/LoginChallengeStore.java`, `identity/web/security/{KakaoClientConfig,KakaoAuthorizationRequestResolver,DbAuthorizationRequestRepository}.java`
- Modify: `identity/web/security/UserSecurityConfig.java`
- Test: `identity/domain/ReturnToPolicyTest.java`, `identity/application/LoginChallengeServiceIT.java`, `identity/web/KakaoLoginStartIT.java`

**Interfaces:**
- Produces:
  - `ReturnToPolicy`: `static String sanitize(@Nullable String requested)`. 허용은 `/`, `/me`, `/deep`, `/deep/...`뿐이고, 그 밖에는 `/`를 돌려준다. `%`, `\`, `?`, `#`, `//`, `.`·`..` 경로 조각, 제어 문자, 앞뒤 공백, 512자 초과는 허용하지 않는다.
  - `record LoginChallenge(String codeVerifier, String returnTo)`
  - `LoginChallengeService`: `void save(String state, String browserToken, String codeVerifier, String returnTo)`, `Optional<LoginChallenge> consume(String state, String browserToken)`
  - `DbAuthorizationRequestRepository implements AuthorizationRequestRepository<OAuth2AuthorizationRequest>`: 소비에 성공하면 요청 속성 `DbAuthorizationRequestRepository.RETURN_TO`(상수)에 `returnTo`를 넣는다.
- `KakaoClientConfig`: `registrationId = "kakao"`, `client_secret_post`, scope `profile_nickname`·`profile_image`, 사용자 이름 속성 `id`, `redirectUri = publicAppOrigin + "/api/v1/auth/kakao/callback"`. PKCE는 `ClientSettings.builder().requireProofKey(true).build()`로 켠다. Spring Security 7.2의 기본 resolver가 이 설정을 보고 PKCE를 적용하므로 `withPkce()` customizer를 더하지 않는다.
- `KakaoAuthorizationRequestResolver`: `GET /api/v1/auth/kakao/start`일 때만 기본 resolver의 `resolve(request, "kakao")`에 위임하고, 그 밖에는 `null`이다.
- 소비 SQL은 조회와 삭제를 나누지 않는다.

```sql
DELETE FROM oauth_challenges
WHERE state_hash = :stateHash AND browser_hash = :browserHash AND expires_at > :now
RETURNING code_verifier, return_to
```

- [ ] **Step 1: 실패하는 테스트 작성**
  - `ReturnToPolicyTest`: `allowsKnownPaths`(`/`, `/me`, `/deep`, `/deep/join/ABC123`), `fallsBackToHome`(`null`, 빈 문자열, `https://evil.example`, `//evil.example`, `/\evil.example`, `/deep/../admin`, `/deep/./x`, `/deep//x`, `/deep%2F..`, `/deep?x=1`, `/deep#x`, `/deeper`, `/me/x`, ` /deep`, 줄바꿈 포함, 513자).
  - `LoginChallengeServiceIT`: `consumesOnce`, `wrongBrowserDoesNotConsume`(이후 올바른 브라우저는 성공), `expiredChallengeIsRejected`(정확히 10분), `concurrentConsumersHaveOneWinner`(스레드 10개 중 1개), `storesOnlyDigests`.
  - `KakaoLoginStartIT`(카카오 활성 속성 지정):
    - `redirectsToKakao`: `client_id`, `response_type=code`, `state`, `code_challenge`, `code_challenge_method=S256`이 있고 client secret은 없다.
    - `redirectUriIgnoresRequestHost`: `Host: internal.example`이어도 `redirect_uri`가 `PUBLIC_APP_ORIGIN` 기준이다.
    - `setsBrowserCookie`: 이름, 경로, `HttpOnly`, `Secure`, `SameSite=Lax`, `Max-Age=600`.
    - `storesSanitizedReturnTo`: 외부 주소를 보내면 DB에는 `/`.
    - `createsNoHttpSession`: `request.getSession(false)`가 `null`.
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "com.mirisallim.identity.*"`. Expected: 컴파일 오류.
- [ ] **Step 3: 구현**: 카카오가 켜졌을 때만 체인에 `oauth2Login`을 붙인다. 콜백에서는 원문 state, 저장한 verifier, 클라이언트 등록 정보로 `OAuth2AuthorizationRequest`를 다시 조립하고 `registration_id`, `code_verifier` 속성을 채운다. 인증되지 않은 API 요청은 계속 401을 받아야 하므로 진입점은 Task 3의 것을 유지한다. start의 저장 오류는 로그인 실패 이동으로 처리한다(핸들러는 Task 5).
- [ ] **Step 4: 통과 확인**: `./gradlew test`. Expected: 전부 PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): start Kakao login with single-use database state"`

---

### Task 5: 로그인 콜백

**Files:**
- Create: `identity/web/security/{DiscardingAuthorizedClientRepository,KakaoUserService,LoginFailure,LoginRedirects,LoginSuccessHandler,LoginFailureHandler}.java`
- Modify: `identity/web/security/{UserSecurityConfig,KakaoClientConfig}.java`
- Test: `identity/web/{KakaoLoginIT,KakaoStub}.java`

**Interfaces:**
- Consumes: Task 2의 `UserSessionService.login`, Task 3의 `AccountCookies`, Task 4의 `RETURN_TO` 속성.
- Produces:
  - `enum LoginFailure { LOGIN_CANCELLED, LOGIN_RESTART_REQUIRED, PROVIDER_UNAVAILABLE, RATE_LIMITED }`
  - `LoginRedirects`: `String success(HttpServletRequest)`, `String failure(HttpServletRequest, LoginFailure)`. 모두 `publicAppOrigin`으로 시작하는 절대 주소다.
  - `KakaoUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User>`: `id`, `kakao_account.profile.nickname`, `kakao_account.profile.thumbnail_image_url`만 읽어 `KakaoProfile`을 담은 사용자를 돌려준다. `id`는 양의 정수여야 하고 문자열로 바꿔 쓴다. 빈 닉네임과 이미지는 `null`이다. 기본 서비스가 `id` 누락이나 빈 본문에 던지는 `IllegalArgumentException`은 `OAuth2AuthenticationException`으로 바꾼다.
- 실패 분류:

| 조건 | 코드 |
|---|---|
| OAuth 오류 `access_denied` | `LOGIN_CANCELLED` |
| 콜백 오류 `server_error`, `temporarily_unavailable` | `PROVIDER_UNAVAILABLE` |
| 원인 예외가 연결 실패·시간 초과, HTTP 5xx, 429 | `PROVIDER_UNAVAILABLE` |
| start의 DB 저장 실패, 그 밖의 서버 내부 오류 | `PROVIDER_UNAVAILABLE` |
| 나머지(state 불일치·만료·재사용, 토큰 4xx, 잘못된 본문) | `LOGIN_RESTART_REQUIRED` |

- [ ] **Step 1: 실패하는 테스트 작성**: `KakaoStub`은 WireMock으로 `/oauth/token`과 `/v2/user/me`를 흉내 낸다. `KakaoLoginIT`:
  - `fullLoginFlow`: start → callback → `/me` 200 → logout 204 → `/me` 401. 이동 주소는 `PUBLIC_APP_ORIGIN + "/deep"`이고 브라우저 쿠키는 지워진다.
  - `sendsVerifierMatchingChallenge`: 토큰 요청의 `code_verifier`를 SHA-256 base64url로 바꾸면 start의 `code_challenge`와 같다. `client_secret`은 본문에 있고 `Authorization` 헤더는 없다.
  - `loginWithoutProfileConsent`, `loginWithLargeKakaoId`(`9007199254740993`이 그대로 저장됨).
  - `sameCallbackTwiceConcurrentlyLogsInOnce`: 하나는 `/deep`, 하나는 `LOGIN_RESTART_REQUIRED`, 토큰 요청은 1회.
  - `callbackFromAnotherBrowserIsRejected`, `expiredStateIsRejected`, `replayedStateIsRejected`, `callbackWithoutParametersIsRejected`: `LOGIN_RESTART_REQUIRED`, 토큰 요청 0회(재사용은 추가 요청 0회).
  - `olderTabMustRestartWhileNewerTabSucceeds`.
  - `cancelledConsentReturnsToLogin`: `/login?error=LOGIN_CANCELLED&returnTo=%2Fdeep`.
  - `tokenEndpointFailures`: 400 → `LOGIN_RESTART_REQUIRED`, 429·500·시간 초과 → `PROVIDER_UNAVAILABLE`, 깨진 JSON → `LOGIN_RESTART_REQUIRED`.
  - `userInfoFailures`: 401 → `LOGIN_RESTART_REQUIRED`, 500·시간 초과 → `PROVIDER_UNAVAILABLE`, `id` 없음·`id: 0`·빈 본문 → `LOGIN_RESTART_REQUIRED`.
  - 모든 실패에서 `mrs_account` 쿠키와 `users`·`auth_sessions` 새 행이 없다.
  - `kakaoTokensAndSecretsNeverReachLogs`: `OutputCaptureExtension`으로 성공 1회와 실패 1회의 로그에 code, state, access·refresh 토큰, 계정 토큰, client secret이 없음을 확인한다.
  - `createsNoHttpSession`: 콜백 뒤에도 `getSession(false)`가 `null`.
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "com.mirisallim.identity.web.KakaoLoginIT"`. Expected: 컴파일 오류.
- [ ] **Step 3: 구현**: 토큰 요청과 프로필 조회 클라이언트 모두에 `kakao.timeout`을 연결·읽기 제한 시간으로 설정한다. 테스트는 이 값을 500ms로 줄인다. 실패 핸들러는 실패 코드만 WARN으로 남긴다. 성공 핸들러에서 DB 저장이 실패해도 `PROVIDER_UNAVAILABLE`로 이동한다.
- [ ] **Step 4: 통과 확인**: `./gradlew test`. Expected: 전부 PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): complete Kakao login and issue account session"`

---

### Task 6: 로그인 속도 제한과 만료 정리

**Files:**
- Create: `identity/web/security/LoginRateLimitFilter.java`, `identity/application/IdentityCleanupJob.java`
- Modify: `identity/web/security/UserSecurityConfig.java`, `identity/persistence/{AuthSessionRepository,LoginChallengeStore}.java`
- Test: `identity/web/LoginRateLimitIT.java`, `identity/application/IdentityCleanupJobIT.java`

**Interfaces:**
- Consumes: `RateLimiter.acquire(RateLimitRule, String)`, `ClientIpResolver.resolve(HttpServletRequest)`, `LoginRedirects.failure`.
- Produces: `IdentityCleanupJob.purge()`. `@Scheduled(cron = "${mirisallim.cleanup.cron}")`, `expires_at <= now`인 인증 세션과 challenge를 지우고 행 수만 로그에 남긴다.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `LoginRateLimitIT`: `twentyFirstStartIsRedirectedToLogin`(`/login?error=RATE_LIMITED`, challenge 행이 늘지 않음), `otherIpIsUnaffected`, `fortyFirstCallbackDoesNotConsumeChallenge`(같은 challenge가 다른 IP에서는 성공), `limitResetsInNextWindow`, `accountEndpointsAreNotCounted`.
  - `IdentityCleanupJobIT`: `purgesOnlyExpiredRows`(정확히 만료 시각인 행은 삭제, 1초 남은 행과 사용자 행은 유지).
- [ ] **Step 2: 실패 확인**: `./gradlew test --tests "*LoginRateLimitIT" --tests "*IdentityCleanupJobIT"`. Expected: 컴파일 오류.
- [ ] **Step 3: 구현**: 필터는 카카오가 켜졌을 때만 체인에 넣고 `OAuth2AuthorizationRequestRedirectFilter`보다 앞에 둔다. `GET` start와 모든 메서드의 callback을 센다.
- [ ] **Step 4: 통과 확인**: `./gradlew test`. Expected: 전부 PASS.
- [ ] **Step 5: Commit**: `git commit -m "feat(api): rate limit login and purge expired auth data"`

---

### Task 7: 문서, 최종 검증, PR

**Files:**
- Create: `docs/adr/0019-single-use-login-state-in-postgres.md`, `docs/adr/0020-discard-kakao-tokens.md`
- Modify: `docs/adr/README.md`, `apps/backend-spring/README.md`, `apps/backend-spring/.env.example`, `docs/superpowers/specs/2026-12-05-spring-backend-design.md` §8, 이 계획서의 체크박스

- [ ] **Step 1: ADR 초안**: 상태는 `제안됨`이다.
  - 0019: `HttpSession` 대신 DB 행을 `DELETE ... RETURNING`으로 소비하고 브라우저 쿠키와 PKCE로 묶는다. 콜백은 상태를 바꾸는 GET이라 ADR 0008의 원칙에서 예외이며, 일회용 state와 브라우저 쿠키가 그 방어를 대신한다. 비용은 로그인 시도마다 쓰기 1회와 먼저 연 탭의 재시작이다. 대안은 `HttpSession`, 서명한 쿠키다.
  - 0020: 카카오 토큰은 프로필 조회 뒤 버린다. 비용은 이후 카카오 API 호출과 연결 끊기에 재로그인이 필요한 것이다. 대안은 암호화 저장이다.
- [ ] **Step 2: 문서 갱신**: README에 `PUBLIC_APP_ORIGIN`, `KAKAO_LOGIN_ENABLED`, `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET`, 인증 API 표, 카카오에 등록할 콜백 주소, 두 쿠키, 정리 대상을 적는다. start·callback은 필터가 처리해 `openapi.json`에 없다는 점도 적는다. `TOKEN_PEPPER` 설명에 계정 세션을 추가한다. `.env.example`에는 `KAKAO_LOGIN_ENABLED=false`와 빈 키를 넣는다. 설계 §8의 410 문장에 "인증 세션 만료는 401"을 덧붙인다.
- [ ] **Step 3: 최종 검증**: `./gradlew clean spotlessCheck build`. Expected: BUILD SUCCESSFUL. `git diff --stat develop...HEAD`에 `apps/backend-spring`과 `docs` 밖의 파일이 없다.
- [ ] **Step 4: 오류 기록 확인**: 사소하지 않은 설계·코드 오류를 고쳤다면 `docs/errors/TEMPLATE.md` 형식으로 기록한다.
- [ ] **Step 5: Commit**: `git commit -m "docs: record login state and Kakao token decisions"`
- [ ] **Step 6: PR**: 사용자 확인 후 push하고 `gh pr create --base develop`. 본문에 `Closes #125`, 범위, 알려진 한계를 쓴다. ADR 승인은 PR에서 받는다. `develop`은 기본 브랜치가 아니므로 병합 후 이슈를 직접 닫는다.

## 알려진 한계

- 카카오의 PKCE 지원은 개발자 포럼 답변으로만 확인했다. PKCE, scope 구분 방식, 콜백 등록은 실제 앱을 연결할 때 검증한다.
- 프론트는 계속 이전 백엔드를 쓴다. `/login?error=` 안내 문구와 로그인 화면 연결은 2-3 계획에서 정한다.
- 심사용 로그인은 제외했다. 계정 삭제 API는 3단계에서 만들고, 여기서는 세션의 cascade 삭제만 준비한다.
