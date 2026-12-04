# 미리살림 백엔드 1단계(기반) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** `apps/backend-spring`에 Java 21 + Spring Boot 프로젝트 골격과, 이후 단계(identity·Light·Deep)가 그대로 올라탈 공통 기반(DB 마이그레이션, 오류 모델, 시간 주입, 보안 기본값, 구조 규칙, OpenAPI 계약 파일, CI, ADR)을 만든다.

**Architecture:** 기능별 패키지(`common`, 이후 `identity`/`light`/`deep`) 아래에 계층(`domain`/`application`/`web`/`persistence`)을 두는 구조이며 헥사고날은 쓰지 않는다. 이 단계는 `common`만 채운다. 모든 변경 요청 경로는 기본 거부(deny-by-default) 보안 체인과 problem+json 오류 모델을 거친다.

**Tech Stack:** Java 21, Spring Boot 4.2.0, Gradle(Kotlin DSL) 래퍼, PostgreSQL 16, Flyway, Spring Data JPA, Spring Security, springdoc-openapi 3.2.1, JUnit 5, AssertJ, Testcontainers, ArchUnit 1.5.1, Spotless(google-java-format), JaCoCo, GitHub Actions.

**Spec:** `docs/superpowers/specs/2026-12-05-spring-backend-design.md` (§6 스택, §7 구조, §10 보안, §11 API 원칙, §12 테스트, §13 1단계, §15 OpenAPI·CI, §16 ADR)

## Global Constraints

- 위치 `apps/backend-spring`, 루트 패키지 `com.mirisallim`. `apps/frontend`, `apps/backend`, 루트 `package-lock.json`은 건드리지 않는다.
- Java 21, Spring Boot **4.2.0**(2026-12-05 기준 최신 GA, Initializr 기본값), PostgreSQL 16. Boot 4는 테스트 슬라이스·Jackson 3(`tools.jackson.*`)·Testcontainers 2 클래스 이름이 3.x와 다르다. 클래스 경로에 실제 있는 타입을 쓰고 추측하지 않는다.
- 스키마의 원본은 Flyway SQL. `spring.jpa.hibernate.ddl-auto=validate`, `spring.jpa.open-in-view=false`.
- 오류 응답은 RFC 9457 problem+json. 오류 본문과 로그에 요청 값(답변·금액·쿠키·초대 코드)과 예외 메시지를 싣지 않는다(§10).
- 시간은 `Clock` 주입, UTC, ISO-8601. 서비스 코드에서 `Instant.now()` 직접 호출 금지.
- 모든 응답에 `Cache-Control: no-store`. 프로세스 메모리에 상태를 두지 않는다.
- 비밀값은 환경 변수로만 주입. 저장소에는 값이 빈 `.env.example`만 둔다.
- 커밋은 Conventional Commits, 백엔드 스코프는 `api`(`feat(api):`, `chore(api):`), 문서는 스코프 없이 `docs:`. `git add <경로>`로 명시해서 stage하고 `git add -A`는 쓰지 않는다. 커밋 전에 `./gradlew spotlessApply`.
- 작업 단위 하나는 이슈, 브랜치(`chore/<이슈번호>-backend-foundation`), PR 하나이며 PR의 base는 `develop`이다(`CLAUDE.md`).
- 이 계획의 명령은 모두 `apps/backend-spring`에서 실행한다(Task 0 제외). Git Bash 기준이다.

## Review Focus

1. 존재하지 않는 경로나 허용되지 않은 요청이 기본 거부(403)되고, 본문이 스택 트레이스 없이 problem+json이다. (Task 3)
2. 깨진 JSON·검증 실패 응답이 400/422 problem+json이고 거절된 입력값을 본문에 되돌려 보내지 않는다. (Task 2)
3. 예상치 못한 예외의 메시지(예: `secret-answer-42`)가 응답 본문과 로그 어디에도 남지 않는다. (Task 2)
4. Origin 검사는 정확 일치만 통과시킨다: 문자열 `null`, 끝 슬래시, 대소문자 차이, 다른 포트는 모두 거절. (Task 3)
5. 오류 응답(403 등)에도 `Cache-Control: no-store`와 보안 헤더가 붙고, 마이그레이션은 두 번 실행해도 안전하다. (Task 3, Task 1)

## File Structure

```text
apps/backend-spring/
├─ build.gradle.kts, settings.gradle.kts, gradlew*, gradle/wrapper/
├─ compose.yaml, .env.example, README.md, openapi.json
└─ src/
   ├─ main/java/com/mirisallim/
   │  ├─ MirisallimApplication.java
   │  └─ common/
   │     ├─ time/ClockConfig.java
   │     ├─ error/   ErrorCode, CommonError, DomainException, ProblemFactory, GlobalExceptionHandler
   │     ├─ security/ SecurityProperties, OriginCheckFilter, ProblemResponseWriter,
   │     │            SecurityBaselineConfig, OpenApiDocsSecurityConfig
   │     └─ openapi/OpenApiConfig.java
   ├─ main/resources/application.yml, db/migration/V1__baseline.sql
   └─ test/java/com/mirisallim/
      ├─ support/PostgresContainerConfig.java, probe/ProbeController.java (테스트 전용)
      ├─ MigrationIT, common/**Test, architecture/*, openapi/*, docs/AdrFormatTest
docs/adr/  README.md, 0000-template.md, 0001~0008-*.md
.github/workflows/backend-spring.yml, .github/dependabot.yml
```

---

### Task 0: 사전 준비 (사용자 확인이 필요한 작업)

이 컴퓨터에는 Java 8만 있고 Docker Desktop은 설치되어 있으나 꺼져 있다. 이슈 생성과 push는 바깥에 영향을 주므로 실행 직전에 사용자에게 확인받는다.

- [ ] **Step 1: JDK 21 설치** — `winget install --id EclipseAdoptium.Temurin.21.JDK -e` 후 새 셸을 연다. 확인: `java -version`이 `21`로 시작한다. PATH가 갱신되지 않으면 설치 경로를 `JAVA_HOME`으로 지정한다.
- [ ] **Step 2: Docker Desktop 실행** — 확인: `docker ps`가 오류 없이 끝난다.
- [ ] **Step 3: 이슈와 브랜치** — 사용자 승인 후 `gh issue create --title "[Backend] 1단계: Spring Boot 기반 골격과 공통 인프라" --body-file <파일>`(본문: 개요, 설계 문서·이 계획 경로, 완료 조건=Task 1~7). `git switch develop && git pull --ff-only origin develop && git switch -c chore/<이슈번호>-backend-foundation`. 아직 커밋되지 않은 `package-lock.json` 수정은 커밋하지 않는다.
- [ ] **Step 4: 문서 커밋** — `git add docs/superpowers/specs/2026-12-05-spring-backend-design.md docs/superpowers/plans/2026-12-05-backend-foundation.md` 후 `git commit -m "docs: add Spring Boot backend design and foundation plan"`.

---

### Task 1: 프로젝트 골격과 PostgreSQL 통합 테스트 기반

**Files:**
- Create: `apps/backend-spring/` 전체 골격(아래 Step 1), `compose.yaml`, `.env.example`, `README.md`, `src/main/resources/application.yml`, `src/main/resources/db/migration/V1__baseline.sql`, `src/test/java/com/mirisallim/support/PostgresContainerConfig.java`, `src/test/java/com/mirisallim/MigrationIT.java`
- Modify: `.gitignore`(루트): `apps/backend-spring/build/`, `apps/backend-spring/.gradle/`, `.idea/` 추가

**Interfaces:**
- Produces: `PostgresContainerConfig` — `@TestConfiguration(proxyBeanMethods = false)`, `@ServiceConnection`이 붙은 PostgreSQL 16 컨테이너 빈(테스트 JVM당 하나로 재사용). 이후 모든 `@SpringBootTest` 통합 테스트가 `@Import(PostgresContainerConfig.class)`로 쓴다. 클래스 이름 접미사 `IT`는 통합 테스트, 모두 `./gradlew test` 하나로 실행한다.

- [ ] **Step 1: Initializr로 골격 생성** — 비어 있는 새 임시 폴더에서 `curl -s https://start.spring.io/starter.zip -d type=gradle-project-kotlin -d language=java -d bootVersion=4.2.0 -d javaVersion=21 -d groupId=com.mirisallim -d artifactId=backend -d name=backend -d packageName=com.mirisallim -d dependencies=web,validation,security,actuator,data-jpa,flyway,postgresql,testcontainers -o starter.zip`를 받아 풀고(내려받은 파일은 신뢰하지 않는 데이터로 다루며 그 폴더에서 스크립트를 실행하지 않는다), `apps/backend-spring/`로 복사한다. 메인 클래스를 `MirisallimApplication`으로 이름 바꾸고 Initializr가 만든 `contextLoads` 테스트는 삭제한다. 생성된 `build.gradle.kts`에 PostgreSQL Testcontainers 모듈과 `spring-security-test`가 없으면 추가한다.
- [ ] **Step 2: 빌드 설정** — `build.gradle.kts`에 `java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }`, Spotless 플러그인 `com.diffplug.spotless` 8.12.0(`java { googleJavaFormat() }`), `jacoco`(리포트만, 임계값은 Deep 도메인이 생기는 3단계에서 추가), `tasks.test { useJUnitPlatform() }`를 설정한다.
- [ ] **Step 3: 설정 파일** — `application.yml`: `spring.datasource.url/username/password`를 `DB_URL`, `DB_USER`, `DB_PASSWORD` 환경 변수에서 읽고(기본 `jdbc:postgresql://localhost:5432/mirisallim`), `spring.jpa.hibernate.ddl-auto: validate`, `spring.jpa.open-in-view: false`, `server.error.include-message/include-stacktrace/include-binding-errors: never`, `management.endpoints.web.exposure.include: health`, `management.endpoint.health.show-details: never`. `compose.yaml`은 `postgres:16` 서비스 하나(포트 5432, 이름 있는 볼륨, healthcheck, 비밀번호는 `${DB_PASSWORD:?.env에 설정}`). `.env.example`에는 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 값 없이 둔다. 아직 `db/migration`에는 아무 파일도 두지 않는다.
- [ ] **Step 4: 실패하는 테스트 작성** — `MigrationIT`(`@SpringBootTest`, `@Import(PostgresContainerConfig.class)`)에 두 테스트:
  - `baselineMigrationIsApplied`: `JdbcClient`로 `select count(*) from flyway_schema_history where version = '1' and success`가 `1`이다.
  - `migratingAgainExecutesNothing`: 주입받은 `Flyway`의 `migrate().migrationsExecuted`가 `0`이다.
- [ ] **Step 5: 실패 확인** — `./gradlew test --tests com.mirisallim.MigrationIT`(Docker 필요). Expected: 두 테스트 FAIL(마이그레이션이 없어 `flyway_schema_history`에 버전 1이 없음).
- [ ] **Step 6: 기준선 마이그레이션 추가 후 통과 확인** — `src/main/resources/db/migration/V1__baseline.sql`에 `SELECT 1;` 한 줄과 "이 파이프라인이 동작함을 증명하는 기준선" 주석만 쓰고 같은 명령을 실행한다. Expected: 2 tests PASS.
- [ ] **Step 7: README와 전체 빌드** — `README.md`에 사전 요구(JDK 21, Docker), `docker compose up -d`, `./gradlew bootRun`, `./gradlew build`를 적는다. `./gradlew spotlessApply build`가 성공한다.
- [ ] **Step 8: Commit** — `git add .gitignore apps/backend-spring` 후 `git commit -m "chore(api): scaffold Spring Boot project with Flyway and Testcontainers"`.

---

### Task 2: 오류 모델(problem+json)과 Clock

**Files:**
- Create: `common/time/ClockConfig.java`, `common/error/{ErrorCode,CommonError,DomainException,ProblemFactory,GlobalExceptionHandler}.java`
- Test: `src/test/java/com/mirisallim/common/error/GlobalExceptionHandlerTest.java`, `common/time/ClockConfigTest.java`, `src/test/java/com/mirisallim/probe/ProbeController.java`(테스트 전용)

**Interfaces:**
- Produces:
  - `interface ErrorCode { String code(); HttpStatus status(); String title(); }`
  - `enum CommonError implements ErrorCode` — `VALIDATION_FAILED`(422), `MALFORMED_REQUEST`(400), `NOT_FOUND`(404), `ACCESS_DENIED`(403), `FORBIDDEN_ORIGIN`(403), `INTERNAL_ERROR`(500). `title()`은 사용자에게 보이는 한국어 한 문장이다.
  - `abstract class DomainException extends RuntimeException` — 생성자 `(ErrorCode)`, `ErrorCode errorCode()`. `getMessage()`는 코드 문자열만 반환한다(입력값 금지).
  - `final class ProblemFactory` — `static ProblemDetail create(ErrorCode, Instant now)`. `type`은 `urn:mirisallim:problem:<code>`, 속성 `code`, `timestamp`(ISO-8601 UTC) 포함, `detail`은 쓰지 않는다.
  - `@Bean Clock clock()` → `Clock.systemUTC()`.
  - `GlobalExceptionHandler`는 `Clock`을 주입받는다.
- 테스트 전용 `ProbeController`: `GET /probe/domain`(`ProbeException`을 던짐, 코드 `PROBE_CONFLICT`, 409), `POST /probe/validate`(`@Valid` 본문 `{name: @NotBlank @Size(max=3)}`), `GET /probe/boom`(`IllegalStateException("secret-answer-42")`).

- [ ] **Step 1: 실패하는 테스트 작성** — `GlobalExceptionHandlerTest`(`@WebMvcTest(ProbeController.class)`, `@AutoConfigureMockMvc(addFilters = false)`, `Clock.fixed(2026-01-01T00:00:00Z)`를 `@Primary`로 제공, `@ExtendWith(OutputCaptureExtension.class)`):
  - `domainExceptionBecomesProblemJson`: 409, `Content-Type`이 `application/problem+json`, `$.type == "urn:mirisallim:problem:PROBE_CONFLICT"`, `$.code == "PROBE_CONFLICT"`, `$.timestamp == "2026-01-01T00:00:00Z"`.
  - `validationFailureReturns422WithFieldNamesButNoRejectedValues`: 본문 `{"name":"secret-value-xyz"}` → 422, `$.code == "VALIDATION_FAILED"`, `$.fieldErrors[0].field == "name"`, `$.fieldErrors[0].reason == "Size"`, 응답 본문 문자열에 `secret-value-xyz`가 없다.
  - `malformedJsonReturns400ProblemJson`: 본문 `{bad` → 400, `$.code == "MALFORMED_REQUEST"`, 본문에 `bad`가 없다.
  - `unexpectedExceptionIsNotEchoedInBodyOrLogs`: `/probe/boom` → 500, `$.code == "INTERNAL_ERROR"`, 응답 본문과 캡처된 로그 모두에 `secret-answer-42`가 없다(로그에는 예외 클래스 이름만 남긴다).
  `ClockConfigTest`: `clockBeanIsUtc` — 컨텍스트의 `Clock` 빈이 하나이고 `getZone()`이 `ZoneOffset.UTC`다.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.*"`. Expected: 컴파일 오류 또는 FAIL(타입 없음).
- [ ] **Step 3: 구현** — 위 Interfaces의 타입을 만든다. `GlobalExceptionHandler`는 `@RestControllerAdvice`로 `DomainException`, `MethodArgumentNotValidException`(필드명과 제약 이름만 `fieldErrors: [{field, reason}]`로, 거절된 값은 제외), `HttpMessageNotReadableException`, `NoResourceFoundException`, 그 밖의 `Exception`을 처리한다. 마지막 핸들러는 예외 클래스 이름과 원인 클래스 이름만 `log.error`로 남긴다(예외 메시지·스택 트레이스의 메시지 부분 제외, PostgreSQL 오류 메시지는 키 값을 담을 수 있다).
- [ ] **Step 4: 통과 확인** — 같은 명령. Expected: 5 tests PASS.
- [ ] **Step 5: Commit** — `git add apps/backend-spring/src && git commit -m "feat(api): add problem+json error model and UTC clock"`.

---

### Task 3: 보안 기본값(기본 거부, 헤더, Origin 검사)

**Files:**
- Create: `common/security/{SecurityProperties,OriginCheckFilter,ProblemResponseWriter,SecurityBaselineConfig}.java`
- Modify: `src/main/resources/application.yml`(`mirisallim.security.allowed-origins: ${ALLOWED_ORIGINS:http://localhost:5173}`)
- Test: `common/security/OriginCheckFilterTest.java`(단위), `common/security/SecurityBaselineIT.java`(통합)

**Interfaces:**
- Consumes: Task 2의 `ProblemFactory`, `CommonError`, `Clock`; Task 1의 `PostgresContainerConfig`.
- Produces:
  - `record SecurityProperties(Set<String> allowedOrigins)` — `@ConfigurationProperties("mirisallim.security")`.
  - `OriginCheckFilter(Set<String> allowedOrigins, ProblemResponseWriter writer)` — `OncePerRequestFilter`. `POST/PUT/PATCH/DELETE`에서 `Origin`이 없거나 허용 목록과 **문자열 정확 일치**하지 않으면 403 `FORBIDDEN_ORIGIN`으로 끊고 체인을 호출하지 않는다. `GET` 등은 검사하지 않는다.
  - `ProblemResponseWriter` — `void write(HttpServletResponse, ErrorCode)`: `application/problem+json` 본문을 쓴다(필터와 보안 예외 핸들러가 공용으로 사용).
  - `SecurityBaselineConfig` — `@Order(Ordered.LOWEST_PRECEDENCE)` `SecurityFilterChain`: stateless, CSRF 비활성(SameSite=Lax와 Origin 검사가 대체, 결정은 ADR로 남김은 Task 6), `GET /actuator/health`만 허용, 나머지는 `denyAll()`, 인증·인가 실패는 `ACCESS_DENIED`(403) problem+json, `OriginCheckFilter`를 체인에 추가, 헤더는 `Cache-Control: no-store`(기본), `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: no-referrer`, HSTS(`max-age=31536000`, HTTPS 요청에만). 이후 단계의 체인(Light, identity)은 더 높은 우선순위로 앞에 추가된다.

- [ ] **Step 1: 실패하는 테스트 작성** — `OriginCheckFilterTest`(`MockHttpServletRequest`/`MockFilterChain`, 허용 목록 `{"https://app.example"}`):
  - `allowsUnsafeMethodFromAllowedOrigin`: POST + `Origin: https://app.example` → 체인 호출됨.
  - `rejectsUnsafeMethodFromUnknownOrigin`: `https://evil.example` → 403, 체인 호출 안 됨.
  - `rejectsUnsafeMethodWithoutOrigin`: Origin 없음 → 403.
  - `matchesOriginExactly`(파라미터화): `null`, `https://app.example/`, `HTTPS://APP.EXAMPLE`, `https://app.example:8443` → 각각 403.
  - `doesNotCheckSafeMethods`: GET + `https://evil.example` → 체인 호출됨.
  `SecurityBaselineIT`(`@SpringBootTest`, `@AutoConfigureMockMvc`, `@Import(PostgresContainerConfig.class)`, 속성 `mirisallim.security.allowed-origins=https://app.example`):
  - `healthEndpointIsOpenAndCarriesSecurityHeaders`: `GET /actuator/health` → 200, `Cache-Control`에 `no-store`, `X-Content-Type-Options == nosniff`, `Content-Security-Policy == "default-src 'none'; frame-ancestors 'none'"`, `Referrer-Policy == no-referrer`; `secure(true)` 요청에서만 `Strict-Transport-Security`에 `max-age=31536000`이 있고 일반 HTTP 요청에는 없다.
  - `unknownPathIsDeniedByDefaultWithProblemJson`: `GET /nothing-here` → 403, `Content-Type`이 `application/problem+json`, `$.code == "ACCESS_DENIED"`, 본문에 `exception`·`trace` 문자열이 없다.
  - `deniedResponseStillCarriesNoStore`: 위 403 응답의 `Cache-Control`에 `no-store`가 있다.
  - `postWithoutOriginIsRejectedBeforeRouting`: `POST /nothing-here`(Origin 없음) → 403 `$.code == "FORBIDDEN_ORIGIN"`.
  - `postFromAllowedOriginToUnknownPathIsStillDenied`: Origin `https://app.example`로 `POST /nothing-here` → 403 `$.code == "ACCESS_DENIED"`.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.common.security.*"`. Expected: 컴파일 오류 또는 FAIL.
- [ ] **Step 3: 구현** — 위 Interfaces대로 만든다. `ProblemResponseWriter`는 `ProblemFactory`와 `Clock`을 사용하고 `ObjectMapper`로 직렬화한다(Boot 4는 Jackson 3 타입이다). 허용 목록 값은 쉼표 구분 환경 변수로 받는다.
- [ ] **Step 4: 통과 확인** — 같은 명령. Expected: 단위 8개와 통합 5개 PASS.
- [ ] **Step 5: Commit** — `git add apps/backend-spring/src && git commit -m "feat(api): add deny-by-default security baseline with origin check"`.

---

### Task 4: ArchUnit 구조 규칙

**Files:**
- Modify: `apps/backend-spring/build.gradle.kts`(`testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")`)
- Create: `src/test/java/com/mirisallim/architecture/{ArchitectureRules,ArchitectureTest,ArchitectureRulesSelfTest}.java`, 위반 예시용 `src/test/java/com/mirisallim/archfixture/**`

**Interfaces:**
- Produces: `ArchitectureRules`의 정적 팩토리(모두 `String root`를 받아 `ArchRule`을 반환, `.allowEmptyShould(true)`):
  - `domainIsFrameworkFree(root)` — `..domain..`이 `org.springframework..`, `jakarta.persistence..`, `org.hibernate..`에 의존하지 않는다.
  - `webDoesNotTouchPersistence(root)` — `..web..`이 `..persistence..`에 의존하지 않는다.
  - `lightDoesNotUseIdentity(root)` — `<root>.light..`가 `<root>.identity..`에 의존하지 않는다.
  - `commonDoesNotDependOnFeatures(root)` — `<root>.common..`이 `light`, `identity`, `deep`에 의존하지 않는다.

- [ ] **Step 1: 실패하는 테스트 작성** — `ArchitectureRulesSelfTest`가 `ClassFileImporter().importPackages("com.mirisallim.archfixture")`로 예시 클래스를 읽고 규칙이 실제로 위반을 잡는지 증명한다. 예시는 `archfixture.light.domain.SpringUsingDomain`(`@Service` 사용), `archfixture.light.web.TouchesPersistence`(`archfixture.light.persistence.Repo` 참조), `archfixture.light.UsesIdentity`(`archfixture.identity.Thing` 참조), `archfixture.common.UsesLight`, 그리고 위반 없는 `archfixture.clean.*`:
  - `eachRuleFailsOnItsViolatingFixture`: 규칙 네 개(root `com.mirisallim.archfixture`) 각각 `rule.check(classes)`가 `AssertionError`를 던진다.
  - `eachRulePassesOnCleanFixture`: `clean` 패키지만 가져와 네 규칙이 모두 통과한다.
  `ArchitectureTest`: `@AnalyzeClasses(packages = "com.mirisallim", importOptions = ImportOption.DoNotIncludeTests.class)`에서 네 규칙(root `com.mirisallim`)을 `@ArchTest`로 실행한다.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.architecture.*"`. Expected: 컴파일 오류(규칙 클래스 없음).
- [ ] **Step 3: 구현** — `ArchitectureRules`와 예시 클래스를 만든다.
- [ ] **Step 4: 통과 확인** — 같은 명령. Expected: 자체 검증 2개와 실제 규칙 4개 PASS.
- [ ] **Step 5: Commit** — `git add apps/backend-spring && git commit -m "test(api): enforce package dependency rules with ArchUnit"`.

---

### Task 5: OpenAPI 계약 파일과 일치 검사

**Files:**
- Modify: `build.gradle.kts`(`implementation("org.springdoc:springdoc-openapi-starter-webmvc-api:3.2.1")`, `tasks.test`에 `systemProperty("openapi.update", System.getProperty("openapi.update") ?: "false")`), `application.yml`(`springdoc.api-docs.enabled: ${OPENAPI_ENABLED:false}`)
- Create: `common/openapi/OpenApiConfig.java`, `common/security/OpenApiDocsSecurityConfig.java`, `apps/backend-spring/openapi.json`(생성물), `src/test/java/com/mirisallim/openapi/{OpenApiContractIT,OpenApiClosedByDefaultIT}.java`

**Interfaces:**
- Consumes: Task 3의 `SecurityBaselineConfig`(기본 거부), Task 1의 `PostgresContainerConfig`.
- Produces: `OpenApiConfig`의 `OpenAPI` 빈(`info.title = "미리살림 API"`, `info.version = "v1"`). `OpenApiDocsSecurityConfig`는 `@ConditionalOnProperty("springdoc.api-docs.enabled", havingValue = "true")`일 때만 `GET /v3/api-docs/**`를 허용하는 더 높은 우선순위 체인이다. 계약 파일은 `servers` 항목을 제외하고 키를 정렬해 들여쓰기한 JSON이다. 프론트가 `api:generate`에서 이 파일을 읽는 연결은 2단계에서 한다.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `OpenApiContractIT`(`@SpringBootTest(properties = "springdoc.api-docs.enabled=true")`, `@AutoConfigureMockMvc`, `@Import(PostgresContainerConfig.class)`): `committedOpenApiMatchesGenerated` — `GET /v3/api-docs`의 본문을 정규화(`servers` 제거, 키 정렬, 들여쓰기)해 `openapi.json`과 비교한다. 시스템 속성 `openapi.update=true`이면 파일을 덮어쓴다.
  - `OpenApiClosedByDefaultIT`(속성 없이 `@SpringBootTest`): `docsEndpointIsClosedByDefault` — `GET /v3/api-docs` → 403.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests "com.mirisallim.openapi.*"`. Expected: FAIL(파일 없음, 설정 없음).
- [ ] **Step 3: 구현** — 위 Interfaces의 설정과 빈을 만든다.
- [ ] **Step 4: 계약 파일 생성** — `./gradlew test --tests com.mirisallim.openapi.OpenApiContractIT -Dopenapi.update=true`로 `openapi.json`을 만들고 내용(제목, 버전, 비어 있는 `paths`)을 확인한다. springdoc 3.2.1이 Boot 4.2.0에서 기동하지 않으면 Boot를 4.1.x로 낮추고 이유를 `docs/adr/0009-boot-version-pin.md`로 남긴다(Task 6의 형식을 따른다).
- [ ] **Step 5: 통과 확인** — `./gradlew test --tests "com.mirisallim.openapi.*"`. Expected: 2 tests PASS. `openapi.json`을 일부러 수정한 뒤 다시 실행해 FAIL이 나는지 확인하고 되돌린다.
- [ ] **Step 6: Commit** — `git add apps/backend-spring && git commit -m "feat(api): generate and verify committed OpenAPI contract"`.

---

### Task 6: ADR 템플릿과 초기 ADR 0001~0008

**Files:**
- Create: `docs/adr/README.md`, `docs/adr/0000-template.md`, `docs/adr/0001-*.md` ~ `0008-*.md`, `apps/backend-spring/src/test/java/com/mirisallim/docs/AdrFormatTest.java`

**Interfaces:**
- Produces: ADR 파일 규칙 — 파일명 `NNNN-kebab-title.md`, 본문에 `## 상태`, `## 배경`, `## 결정`, `## 검토한 대안`, `## 결과` 제목, 상태 값은 `제안됨` | `승인됨` | `폐기됨(NNNN로 대체)` 중 하나로 시작, 파일당 30줄 이하. `README.md`는 규칙(설계 문서 §16)과 모든 ADR 파일명의 색인을 담는다.

내용의 원본은 설계 문서다. 각 ADR은 "결정, 대안, 근거"를 15줄 안팎의 한국어로 쓴다.

| 번호 | 제목 | 결정 | 검토한 대안 | 근거 |
|---|---|---|---|---|
| 0001 | PostgreSQL과 JPA | PostgreSQL + Spring Data JPA, 스키마는 Flyway | MongoDB 유지 | §5, §6 |
| 0002 | 처음부터 재작성 | 이전 설계와 무관하게 새로 설계 | 계약 유지 이식, Strangler | §5 |
| 0003 | 서버 세션과 필터 체인 둘 | 불투명 토큰 서버 세션, Light 참여자와 Kakao 사용자 체인 분리 | JWT, 기본 HttpSession, 단일 세션 테이블 | §5, §10, §15 |
| 0004 | 폴링 | 상태 조회 폴링과 지수 백오프 | SSE, WebSocket | §15 |
| 0005 | 동시 제출의 비관적 락 | 세션 행 `PESSIMISTIC_WRITE` | 낙관적 락(`@Version`) | §9 |
| 0006 | 금액은 원 단위 정수 | `BigDecimal`/`NUMERIC(19,0)`, 부동소수점 금지 | `double`, 소수 금액 | §4, §8 |
| 0007 | 헥사고날 미채택 | 기능별 패키지 + 계층 + 순수 도메인 규칙, `application`이 Spring Data를 직접 사용 | 헥사고날 풀세트, 헥사고날 라이트 | §5, §7 |
| 0008 | CSRF 토큰 대신 Origin 검사 | 상태 비저장 API에서 CSRF 토큰을 끄고 SameSite=Lax와 Origin 정확 일치 검사로 방어(Task 3) | Spring 기본 CSRF 토큰 | §10 |

- [ ] **Step 1: 실패하는 테스트 작성** — `AdrFormatTest`(작업 디렉터리 `apps/backend-spring` 기준 `Path.of("../../docs/adr")`):
  - `adrFilesFollowTemplate`: `0000` 템플릿을 제외한 모든 `NNNN-*.md`가 다섯 제목을 포함하고, `## 상태` 다음 첫 값이 허용된 상태로 시작하며, 30줄 이하다.
  - `adrNumbersAreContiguousFromOne`: 번호가 `0001`부터 빈틈없이 이어진다.
  - `readmeIndexListsEveryAdr`: `README.md`에 모든 ADR 파일명이 들어 있다.
- [ ] **Step 2: 실패 확인** — `./gradlew test --tests com.mirisallim.docs.AdrFormatTest`. Expected: FAIL(폴더 없음).
- [ ] **Step 3: 작성** — 템플릿, README, 위 표의 ADR을 쓴다. 이 단계에서 승인된 결정이므로 상태는 모두 `승인됨`이다.
- [ ] **Step 4: 통과 확인** — 같은 명령. Expected: 3 tests PASS.
- [ ] **Step 5: Commit** — `git add docs/adr apps/backend-spring/src/test && git commit -m "docs: add ADR template and initial decision records"`.

---

### Task 7: CI 워크플로와 의존성 점검

**Files:**
- Create: `.github/workflows/backend-spring.yml`, `.github/dependabot.yml`

**Interfaces:**
- Consumes: Task 1~6의 `./gradlew build`(Spotless 검사, 모든 테스트, JaCoCo 리포트, OpenAPI 일치 검사, ADR 형식 검사가 모두 포함된다).
- Produces: PR과 `develop`/`main` push에서 `apps/backend-spring/**`, `docs/adr/**`, 이 워크플로 파일이 바뀔 때 실행되는 `build` 잡. 기존 `backend.yml`(Python)과 `frontend.yml`은 수정하지 않는다.

- [ ] **Step 1: 액션 최신 메이저 확인** — `gh api repos/actions/checkout/releases/latest --jq .tag_name`와 같은 명령으로 `actions/checkout`, `actions/setup-java`, `gradle/actions/setup-gradle`, `actions/upload-artifact`의 최신 메이저를 확인해 아래 워크플로에 쓴다.
- [ ] **Step 2: 워크플로 작성** — `ubuntu-latest`, `timeout-minutes: 20`, 단계: checkout → setup-java(Temurin 21) → setup-gradle → `working-directory: apps/backend-spring`에서 `./gradlew build --no-daemon` → 실패 시 `build/reports/tests`를 아티팩트로 업로드. Testcontainers는 러너의 Docker를 그대로 쓴다.
- [ ] **Step 3: Dependabot 설정** — `.github/dependabot.yml`에 `gradle`(디렉터리 `/apps/backend-spring`, 주 1회)과 `github-actions`(디렉터리 `/`, 주 1회)를 둔다.
- [ ] **Step 4: 로컬 최종 검증** — `./gradlew clean spotlessCheck build`. Expected: BUILD SUCCESSFUL, 모든 테스트 PASS.
- [ ] **Step 5: Commit** — `git add .github/workflows/backend-spring.yml .github/dependabot.yml && git commit -m "chore(api): add CI workflow and dependabot for backend"`.
- [ ] **Step 6: 원격 검증(사용자 승인 후)** — `git push -u origin <브랜치>` 후 `gh run list --branch <브랜치> --limit 1`, `gh run watch <run-id>`. Expected: `backend-spring` 워크플로 성공. 이어서 `CLAUDE.md`의 규칙대로 `gh pr create --base develop`(본문에 `Closes #<이슈번호>`)를 사용자 승인 후 실행하고, 병합 뒤 설계 문서 §13의 1단계 항목을 완료로 표시한다.
