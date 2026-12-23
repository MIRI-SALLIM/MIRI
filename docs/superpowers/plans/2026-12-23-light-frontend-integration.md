# 2-3 Light 화면 연동 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Light 화면이 새 Spring 백엔드로 끝까지 동작하고, Deep과 로그인은 이전 백엔드로 그대로 동작한다.

**Architecture:** 개발 서버 프록시가 `/api/v1/light/**`만 Spring으로 보낸다. 화면은 API 클라이언트 하나를 쓰고, 타입은 두 OpenAPI 파일에서 따로 만들어 경로 단위로 합친다. 대기 화면의 간격 계산은 순수 함수로 두고 훅이 시간과 탭 상태를 맡는다.

**Tech Stack:** React 18, TanStack Query 5, openapi-fetch, openapi-typescript, Vitest, Playwright, Spring Boot 4.2, springdoc 3.2, PostgreSQL 16.

**Spec:** `docs/superpowers/specs/2026-12-23-light-frontend-integration-design.md`

## Global Constraints

- 새 npm·Gradle 의존성을 추가하지 않는다. 루트 `package-lock.json`과 `apps/frontend/openapi.json`, `apps/backend/**`는 수정하지 않는다.
- `schema.d.ts`와 `light-schema.d.ts`는 생성물이다. `api:generate`로만 바꾼다.
- `vercel.json`은 수정하지 않는다(설계 §6).
- 로그인, `shared/lib/polling`, `*deep*` 파일의 동작은 바꾸지 않는다.
- FSD 경계(ESLint)를 지킨다. feature끼리 import하지 않고, 함께 쓰는 것은 `entities/session`에 둔다.
- 답, 토큰, 쿠키, 초대 코드를 웹 저장소나 로그에 남기지 않는다. 지금처럼 `activeSessionId`만 저장한다.
- 커밋은 프론트 `feat(web):`·`fix(web):`, 백엔드 `feat(api):`·`fix(api):`, 문서 `docs:`. `git add <경로>`만 쓴다.
- 프론트 명령은 저장소 루트에서, Gradle 명령은 `apps/backend-spring`에서 실행한다. 백엔드 테스트와 E2E에는 Docker가 필요하다.

## Review Focus

1. 이전 백엔드의 `mrs_participant` 쿠키(경로 `/`)가 남은 브라우저에서도 새 세션이 열린다. → Task 4
2. 초대 화면을 여러 번 열어 429가 나면 "만료된 링크"가 아니라 잠시 후 다시 하라는 안내가 나온다. → Task 6
3. 참여 응답을 받지 못해 다시 눌러도 같은 멱등성 키를 쓰고, 방금 참여한 세션을 "이전 세션"으로 경고하지 않는다. → Task 6
4. 30분 뒤 멈춘 화면에서 탭으로 돌아오면 확인이 다시 시작된다. → Task 5
5. 답을 비운 문항(`null`)을 저장하고 결과까지 볼 수 있다. → Task 1(계약), Task 4(E2E)

## File Structure

| 파일 | 역할 |
|---|---|
| `apps/backend-spring/.../common/openapi/RecordNullabilityConverter.java` (생성) | record의 필수·`null` 가능 여부를 계약에 표시 |
| `apps/frontend/src/shared/api/light-schema.d.ts` (생성물) | 새 계약의 타입 |
| `apps/frontend/src/shared/api/allowed-operations.ts` | 이전·Light 허용 목록과 합친 경로 타입 |
| `apps/frontend/src/features/poll-session-status/lib/status-interval.ts` (생성) | 지난 시간으로 간격을 정하는 순수 함수 |
| `apps/frontend/src/entities/session/lib/resume-path.ts` (생성) | 이어서 할 화면 경로 |
| `apps/frontend/src/entities/session/ui/ActiveSessionNotice.tsx` (생성) | 덮어쓰기 경고 |

---

### Task 0: 준비

- [ ] **Step 1:** Docker를 켜고 `docker info`와 `java -version`(21)을 확인한다.
- [ ] **Step 2:** 이슈 `[Frontend] 2-3단계: Light 화면을 새 백엔드에 연결`을 만든다. 본문은 이 계획에서 가져온다(`CLAUDE.md` §1 항목).
- [ ] **Step 3:** 최신 `develop`에서 `feature/<이슈번호>-light-frontend-integration`을 만든다.
- [ ] **Step 4:** 시작 전 기준선을 확인한다. `CLAUDE.md` §4의 프론트 검증 다섯 개와 `./gradlew build`가 모두 통과해야 한다. 실패가 있으면 먼저 보고한다.
- [ ] **Step 5:** 설계와 계획을 커밋한다: `docs: plan Light frontend integration`

### Task 1: 새 계약에 필수·null 표시

**Files:**
- Create: `apps/backend-spring/src/main/java/com/mirisallim/common/openapi/RecordNullabilityConverter.java`
- Modify: `common/openapi/OpenApiConfig.java`, `light/web/SaveInputRequest.java`, `light/web/InputResponse.java`, `src/main/resources/application.yml`, `openapi.json`, `README.md`
- Test: `src/test/java/com/mirisallim/openapi/OpenApiContractIT.java`

**Interfaces:**
- Produces: `openapi.json`에서 record 응답 필드가 `required`이고, `ComparisonView`의 `myAnswer`·`myAnswerLabel`·`partnerAnswer`·`partnerAnswerLabel`·`myGuess`와 `answers`·`guesses`의 원소가 `null` 가능하다.

- [ ] **Step 1: 실패하는 테스트를 쓴다.** `OpenApiContractIT`에 추가한다.

```java
@Test
void responseFieldsAreRequiredAndNullableOnesSaySo() throws Exception {
  JsonNode schemas = CONTRACT_MAPPER.readTree(fetchDocs()).at("/components/schemas");

  assertThat(names(schemas.at("/SessionResponse/required")))
      .containsExactlyInAnyOrder(
          "id", "invitationCode", "myRole", "status", "createdAt", "expiresAt");
  assertThat(names(schemas.at("/ComparisonView/required"))).contains("myAnswer", "isHit");
  assertThat(names(schemas.at("/ComparisonView/properties/myAnswer/type")))
      .containsExactlyInAnyOrder("integer", "null");
  assertThat(names(schemas.at("/SaveInputRequest/properties/answers/items/type")))
      .containsExactlyInAnyOrder("integer", "null");
  // NON_NULL 직렬화라 값이 없으면 필드가 빠진다.
  assertThat(names(schemas.at("/AccountResponse/required"))).containsExactly("userId");
}

private static List<String> names(JsonNode array) {
  return array.valueStream().map(JsonNode::asString).toList();
}
```

- [ ] **Step 2:** `./gradlew test --tests '*OpenApiContractIT'` → 새 테스트가 `required` 없음으로 FAIL.
- [ ] **Step 3: 구현한다.** `RecordNullabilityConverter implements io.swagger.v3.core.converter.ModelConverter`를 `OpenApiConfig`의 빈으로 등록한다. 다음 converter가 만든 스키마에 record 구성 요소 규칙을 적용한다.
  - `@Nullable`이 아니면 `required`에 넣는다.
  - `@Nullable`이고 클래스가 `@JsonInclude(NON_NULL)`이면 선택 필드로 둔다.
  - 그 밖의 `@Nullable`은 `required`에 넣고 타입에 `null`을 더한다.
  - JSON 이름은 `@JsonProperty`가 있으면 그 값을 쓴다.
  - `SaveInputRequest`와 `InputResponse`의 리스트 원소에는 `@Nullable`을 붙인다. converter가 원소 타입의 `@Nullable`을 읽을 수 없으면 `@ArraySchema`로 직접 적고 PR에 남긴다.
- [ ] **Step 4:** `application.yml`의 `allowed-origins` 기본값을 `http://localhost:5173,http://127.0.0.1:5173`으로 바꾸고 README 표도 맞춘다. Vite가 `127.0.0.1`로 열려 지금 기본값으로는 모든 POST가 403이다.
- [ ] **Step 5:** `./gradlew spotlessApply test -Dopenapi.update=true` 실행 뒤 `git diff openapi.json`에 `required`와 `null` 타입 외의 변경이 없는지 본다. 이어서 `./gradlew build` → PASS.
- [ ] **Step 6:** 커밋: `feat(api): mark required and nullable fields in the contract`

### Task 2: 알림 제거

**Files:**
- Delete: `apps/frontend/src/features/send-nudge/`
- Modify: `src/widgets/waiting-status/ui/WaitingStatus.tsx`, `src/shared/api/allowed-operations.ts`, `src/shared/api/client.ts`(주석의 nudge 문장)
- Test: `src/pages/waiting/ui/WaitingPage.test.tsx`, `src/shared/api/allowed-operations.test.ts`

- [ ] **Step 1: 테스트를 바꾼다.** 알림 테스트 네 개(`nudges the partner…`, `promises the reveal button…`, `explains when the nudge…`, `keeps a nudge timeout…`)를 아래 하나로 바꾸고, `respondWith`의 `nudge`와 허용 목록의 nudge 줄을 지운다.

```tsx
it("offers the invitation link instead of a nudge after the partner joined", async () => {
  respondWith({ status: () => jsonResponse(sessionStatus({ partnerJoined: true }), 200) });
  renderWaiting();

  expect(await screen.findByText("상대가 답을 고르는 중이에요")).toBeInTheDocument();
  expect(
    screen.getByText(
      "상대가 제출하면 여기에 결과 보기 버튼이 나타나요. 상대가 화면을 닫았다면 초대 링크를 다시 보내 주세요. 참여했던 브라우저에서 열면 이어서 답할 수 있어요.",
    ),
  ).toBeInTheDocument();
  expect(await screen.findByRole("button", { name: "초대 링크 복사" })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "알림 보내기" })).not.toBeInTheDocument();
});
```

- [ ] **Step 2:** `npm --workspace @mirisallim/frontend run test -- --run src/pages/waiting src/shared/api` → 새 테스트 FAIL.
- [ ] **Step 3:** `WaitingStatus`에서 nudge mutation과 `toNudgeMessage`를 지우고, `activeSession` 조회 조건에서 `!partnerJoined`를 뺀다. 링크 복사 버튼을 두 상태가 함께 쓴다.
- [ ] **Step 4:** 같은 명령과 `typecheck`, `lint` → PASS. `grep -ri nudge apps/frontend/src`에 `schema.d.ts`와 Light 테스트의 `partnerNudgedAt`만 남는다(후자는 Task 3에서 지운다).
- [ ] **Step 5:** 커밋: `feat(web): replace the nudge with the invitation link`

### Task 3: Light를 새 계약으로 전환

**Files:**
- Create: `src/shared/api/light-schema.d.ts`(생성물)
- Modify: `scripts/generate-api-types.js`, `package.json`(`api:check`), `vite.config.ts`, `src/shared/api/{allowed-operations,errors,client,index}.ts`, `src/entities/{light-answer,light-question,light-result}/model/types.ts`, `src/entities/session/api/active-session.ts`, `src/features/{create-session,join-session,poll-session-status,save-light-answer,submit-light-form,get-light-result}/api/*.ts`, `src/widgets/light-question-card/ui/LightQuestionCard.tsx`
- Test: 위 경로를 쓰는 기존 테스트, `src/shared/api/*.test.ts`, `*.type-test.ts`

**Interfaces:**
- Produces: `lightOperations`, `legacyOperations`, `allowedOperations`(둘을 이은 배열), `AllowedPaths`(두 계약의 합), `type LightComponents`(`light-schema`의 `components`). `apiClient`와 `requestApi`의 이름과 사용법은 그대로다.

경로는 이렇게 바뀐다. 경로 변수는 `session_id`에서 `id`가 된다.

| 이전 | 새 경로 |
|---|---|
| `POST /api/v1/sessions` | `POST /api/v1/light/sessions` (본문 없음) |
| `GET /api/v1/me/session` | `GET /api/v1/light/me/session` |
| `GET /api/v1/invitations/{code}`, `POST …/join` | `/api/v1/light/invitations/{code}`, `…/join` |
| `/api/v1/sessions/{session_id}/{me/input, me/submit, status, result}` | `/api/v1/light/sessions/{id}/{같음}` |
| `GET /api/v1/light/questions` | 같음 (타입만 새 계약) |

- [ ] **Step 1: 실패하는 테스트를 쓴다.** `errors.test.ts`에 추가하고, 허용 목록·타입 테스트와 Light 테스트의 경로·오류 본문·`partnerNudgedAt`·세션 fixture를 새 계약에 맞춘다. Deep 테스트는 바꾸지 않는다.

```ts
it("reads the code from a problem+json body", () => {
  const error = createApiError(new Response(null, { status: 410 }), {
    code: "SESSION_EXPIRED",
    status: 410,
    title: "기간이 끝난 진단 세션입니다.",
  });
  expect(error).toMatchObject({ code: "SESSION_EXPIRED", kind: "expired", status: 410 });
});

it("still reads the previous envelope used by the deep API", () => {
  const error = createApiError(new Response(null, { status: 409 }), { error: { code: "PLAN_LOCKED" } });
  expect(error).toMatchObject({ code: "PLAN_LOCKED", kind: "conflict" });
});
```

`allowed-operations.type-test.ts`에는 `client.GET("/api/v1/light/me/session")`이 컴파일되고 `client.GET("/api/v1/me/session")`이 `@ts-expect-error`인 것을 넣는다. `result.type-test.ts`는 `LightComponents["schemas"]["LightResultResponse"]`로 같은 검사를 한다.

- [ ] **Step 2:** `npm --workspace @mirisallim/frontend run test -- --run src/shared/api` → FAIL.
- [ ] **Step 3: 타입을 만든다.** 생성 스크립트가 `openapi.json → schema.d.ts`와 `../backend-spring/openapi.json → light-schema.d.ts`를 차례로 만든다. `api:check`는 두 파일을 모두 비교한다. `npm --workspace @mirisallim/frontend run api:generate`.
- [ ] **Step 4: 구현한다.**
  - 엔티티 타입 이름(`LightQuestion`, `LightResult` 등)은 유지하고 가리키는 스키마만 `QuestionView`, `LightResultView`, `ComparisonView`, `TypeView`, `QuestionSetResponse`, `InputResponse`로 바꾼다.
  - `saveLightInput`은 `Idempotency-Key`를 보내지 않는다. 새 계약에 없다.
  - `LightQuestionCard`의 `scaleConfig` 대체 경로를 지운다. 새 계약에 없다.
  - Vite 프록시에 `"^/api/v1/light/"` → `MIRISALLIM_LIGHT_API_PROXY_TARGET`(기본 `http://127.0.0.1:8080`)을 `"/api"`보다 먼저 둔다.
- [ ] **Step 5:** `api:check`, `typecheck`, `lint`, `test -- --run`, `build` → 모두 PASS. `api:check`는 새 파일을 stage한 뒤 확인한다.
- [ ] **Step 6:** 커밋: `feat(web): connect Light to the Spring API`

### Task 4: 두 백엔드로 E2E 실행

**Files:**
- Modify: `apps/frontend/playwright.config.ts`, `e2e/{light-flow,privacy-gate,accessibility,production-smoke}.spec.ts`, `e2e/support/light-flow.ts`, `.github/workflows/frontend.yml`
- Test: `src/shared/config/frontend-ci-policy.test.ts`

- [ ] **Step 1: 실패하는 테스트를 쓴다.** `frontend-ci-policy.test.ts`에 추가한다.

```ts
it("runs the end-to-end tests against both backends", () => {
  expect(workflowSource).toContain("image: postgres:16");
  expect(workflowSource).toContain('java-version: "21"');
  expect(workflowSource.match(/apps\/backend-spring\/\*\*/g)).toHaveLength(2);
  expect(playwrightConfigSource).toContain("MIRISALLIM_LIGHT_API_PROXY_TARGET");
  expect(playwrightConfigSource).toContain("/actuator/health");
});
```

- [ ] **Step 2:** 해당 테스트 파일만 실행 → FAIL.
- [ ] **Step 3: Playwright 서버를 더한다.** 이름 `backend-spring`, 작업 폴더 `../backend-spring`, 명령은 Windows면 `gradlew.bat bootRun`, 아니면 `./gradlew bootRun`, 확인 주소 `http://127.0.0.1:8080/actuator/health`, 제한 180초. 환경 변수는 다음과 같다.

| 이름 | 값 |
|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | 환경 변수, 없으면 `jdbc:postgresql://127.0.0.1:5432/mirisallim`, `mirisallim`, `mirisallim` |
| `TOKEN_PEPPER` | `local-e2e-spring-token-pepper-32-chars` |
| `ALLOWED_ORIGINS` | `http://127.0.0.1:4173` |
| `MIRISALLIM_LIGHT_COOKIESECURE` | `false` |
| `MIRISALLIM_LIGHT_CREATE_LIMIT`, `MIRISALLIM_LIGHT_INVITEPERIP_LIMIT` | `1000` |

- [ ] **Step 4: E2E를 바꾼다.** `/api/v1/me/session`과 `/api/v1/sessions/…/result`를 새 경로로 바꾼다. `light-flow.spec.ts`에 두 가지를 더한다.
  - `a cookie from the previous backend does not block a new session`: 경로 `/`의 `mrs_participant=stale` 쿠키를 넣고 시작한 뒤 한 문항을 저장하고 새로고침해도 답이 남아 있다.
  - `a skipped question still leads to a result`: A가 첫 문항을 비우고 둘 다 제출해도 양쪽에 결과가 열린다.
- [ ] **Step 5: CI를 바꾼다.** `postgres:16` 서비스와 상태 확인, `actions/setup-java`(temurin 21), `gradle/actions/setup-gradle`, `DB_*` 값을 더한다. `apps/backend-spring/**`을 `pull_request`와 `push` 경로에 넣는다. MongoDB와 Python 단계는 Deep 때문에 유지한다.
- [ ] **Step 6:** PostgreSQL을 띄우고 `npm --workspace @mirisallim/frontend run test:e2e` → Light와 Deep 모두 PASS(`production-smoke`는 건너뜀). 새 API의 문제가 나오면 고치고, 사소하지 않으면 `docs/errors/`에 기록한다.
- [ ] **Step 7:** 커밋: `test(web): run end-to-end tests against both backends`

### Task 5: 대기 화면 확인 간격

> 구현 뒤 사용자와 간격을 다시 정했다: 5분까지 5초, 15분까지 10초, 30분까지 20초이고 참여 여부로 나누지 않는다. 아래의 간격 값 대신 ADR 0022를 따른다.

**Files:**
- Create: `src/features/poll-session-status/lib/status-interval.ts`, `lib/status-interval.test.ts`
- Modify: `src/features/poll-session-status/{index.ts,model/use-session-status.ts}`, `src/widgets/waiting-status/ui/WaitingStatus.tsx`
- Test: `src/pages/waiting/ui/WaitingPage.test.tsx`

**Interfaces:**
- Produces: `STATUS_POLL_LIMIT_MS = 1_800_000`, `getStatusInterval(elapsedMs: number, partnerJoined: boolean): number | false`. `SessionStatusResult`에 `isPaused: boolean`과 `checkNow: () => void`가 더해진다.

- [ ] **Step 1: 실패하는 테스트를 쓴다.**

```ts
it.each([
  [0, false, 2_000], [0, true, 1_000], [119_999, true, 1_000],
  [120_000, true, 5_000], [120_000, false, 5_000],
  [300_000, true, 15_000], [900_000, true, 30_000],
  [1_799_999, false, 30_000], [1_800_000, true, false],
])("at %i ms with partnerJoined=%s polls every %s", (elapsed, joined, expected) => {
  expect(getStatusInterval(elapsed, joined)).toBe(expected);
});
```

`WaitingPage.test.tsx`에는 가짜 타이머로 다음을 확인하는 테스트를 더한다. 옛 상수를 쓰는 테스트는 `1_000`과 `2_000`을 직접 쓴다.
  - `stops after thirty minutes and offers a manual check`: 30분 뒤 "자동 확인을 멈췄어요"가 보이고 5분이 더 지나도 요청 수가 같다.
  - `checks again at the fast interval after a manual check`: "지금 확인하기"를 누르면 바로 1번, 1초 뒤 1번 더 요청한다.
  - `restarts when the tab becomes visible again`: 멈춘 뒤 `visibilitychange`(visible)에서 다시 요청한다.
  - `restarts the fast interval when the partner joins`: 10분 뒤 참여가 확인되면 다음 요청이 1초 뒤다.

- [ ] **Step 2:** `test -- --run src/features/poll-session-status src/pages/waiting` → FAIL.
- [ ] **Step 3: 구현한다.** 훅이 시작 시각을 ref로 들고, 30분 타이머로 `isPaused`를 바꾼다. `partnerJoined`가 `true`로 바뀔 때, 탭이 다시 보일 때, `checkNow`를 부를 때 시작 시각과 타이머를 초기화한다. 탭이 다시 보일 때와 `checkNow`는 바로 다시 조회한다. 결과가 준비됐거나 끝난 세션이면 다시 시작하지 않는다. 멈춘 동안에도 마지막 상태 카드는 그대로 두고 그 아래에 안내와 버튼을 보인다.
- [ ] **Step 4:** 같은 명령 → PASS. 옛 간격 상수와 그 주석, `keeps both polling intervals…` 테스트를 지운다.
- [ ] **Step 5:** 커밋: `feat(web): back off waiting status checks and stop after 30 minutes`

### Task 6: 이어서 하기와 덮어쓰기 경고

**Files:**
- Create: `src/entities/session/lib/resume-path.ts`, `src/entities/session/ui/ActiveSessionNotice.tsx`
- Modify: `src/entities/session/index.ts`, `src/features/create-session/ui/StartLightButton.tsx`, `src/features/join-session/ui/JoinSessionButton.tsx`, `src/pages/invite/ui/InvitePage.tsx`
- Test: 위 세 화면의 테스트(`StartLightButton.test.tsx`, `JoinSessionButton.test.tsx`, `InvitePage.test.tsx`), `LandingPage.test.tsx`

**Interfaces:**
- Consumes: `fetchActiveSession(): Promise<ActiveSession>`(Task 3).
- Produces:
  - `resolveResumePath(sessionId: string): Promise<string>`: 상태의 `meCompleted`가 참이면 `/waiting/{id}`, 아니면 `/light/1`.
  - `findActiveSession(): Promise<ActiveSession | null>`: 조회가 실패하면 이유와 상관없이 `null`.
  - `ActiveSessionNotice({ replaceLabel, onReplace, onResume, disabled? })`: 설계 §5.6의 문구와 버튼 둘.

- [ ] **Step 1: 실패하는 테스트를 쓴다.**
  - `StartLightButton`: 활성 세션이 있으면 `POST` 없이 경고가 보인다. "새로 시작하기"를 누르면 `POST` 한 번. "이어서 하기"는 `POST` 없이 `/light/1` 또는 `/waiting/{id}`로 간다. `me/session`이 401, 410, 503이면 경고 없이 시작한다.
  - `JoinSessionButton`: 다른 세션이면 경고가 보이고 버튼은 "새 초대에 참여하기"다. 첫 `join`이 네트워크 오류로 끝난 뒤 다시 누르면 `me/session`을 다시 확인하지 않고 같은 `Idempotency-Key`로 요청한다. 설계 §5.7의 코드별 문구 네 개를 `it.each`로 확인한다.
  - `InvitePage`: 내 세션의 초대 코드와 같으면 "이어서 하기"가 보이고 `GET /invitations`를 부르지 않는다. 429면 "요청이 많아요. 잠시 후 다시 시도해 주세요."가 보이고 "사용할 수 없는 초대 링크예요"는 없다. 창 포커스로 다시 조회하지 않는다.
- [ ] **Step 2:** `test -- --run src/features/create-session src/features/join-session src/pages/invite src/pages/landing` → 새 테스트 FAIL.
- [ ] **Step 3: 구현한다.**
  - 활성 세션 확인은 새 시도의 첫 클릭에서만 한다. 멱등성 키가 이미 있으면 건너뛴다.
  - 이어서 할 때 `sessionStorage`의 `activeSessionId`를 그 세션 ID로 맞춘 뒤 이동한다.
  - 초대 화면은 활성 세션 조회가 끝난 뒤, 코드가 다를 때만 초대를 조회한다. 코드는 앞뒤 공백을 빼고 대문자로 바꿔 비교한다.
- [ ] **Step 4:** 같은 명령 → PASS. `light-flow.spec.ts`에 `the partner resumes from the same invitation link`를 더한다. B가 참여해 한 문항을 답하고 탭을 닫은 뒤, 같은 컨텍스트의 새 탭에서 초대 링크를 열어 이어서 제출하고 양쪽이 결과를 본다. `test:e2e -- light-flow` → PASS.
- [ ] **Step 5:** 커밋: `feat(web): resume or confirm before replacing a Light session`

### Task 7: 기록과 최종 확인

**Files:**
- Create: `docs/adr/0021-split-light-and-deep-backends.md`, `docs/adr/0022-waiting-poll-schedule.md`
- Modify: `docs/adr/README.md`, `docs/superpowers/specs/2026-12-05-spring-backend-design.md`(§13, §15에 이 설계 링크와 로그인 이전 시점), `docs/operations/frontend-deployment.md`(설계 §6의 배포 작업), `docs/PROJECT_CONTEXT.md`, `apps/backend-spring/README.md`(화면과 함께 실행하는 법), `CLAUDE.md`(계약이 두 벌이라는 특이사항)

- [ ] **Step 1:** ADR 두 개를 `제안됨`, 30줄 이하로 쓰고 색인에 넣는다. `./gradlew test --tests '*AdrFormatTest'` → PASS.
- [ ] **Step 2:** 나머지 문서를 고친다. 커밋: `docs: record the Light integration decisions`
- [ ] **Step 3: 최종 확인.** `api:check`, `lint`, `typecheck`, `test -- --run`, `build`, `test:e2e`, `./gradlew clean build`가 모두 통과한다. `git diff --stat develop`에 `apps/backend/`, `apps/frontend/openapi.json`, `package-lock.json`, `vercel.json`이 없다.
- [ ] **Step 4: 화면을 직접 본다.** 휴대폰과 데스크톱 크기에서 경고, 이어서 하기, 멈춤 안내의 줄바꿈과 가로 넘침을 확인한다.
- [ ] **Step 5:** 사용자 확인을 받고 push한 뒤 `develop` 대상 PR을 만든다. 본문에 운영 Light가 배포 작업 전까지 동작하지 않는다고 쓴다.
- [ ] **Step 6: 병합 직전에** `https://mirisalim-backend-production.up.railway.app/health`를 확인한다. 200이면 병합을 멈추고 사용자에게 묻는다(설계 §6). 병합 뒤 이슈는 직접 닫는다.
