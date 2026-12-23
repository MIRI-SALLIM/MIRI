# 미리살림 백엔드 (Spring Boot)

Java 21, Spring Boot, PostgreSQL 16으로 만드는 새 백엔드다. 설계는 `docs/superpowers/specs/2026-12-05-spring-backend-design.md`에 있다.

## 사전 요구

- JDK 21
- Docker (로컬 PostgreSQL과 Testcontainers 통합 테스트에 필요)

## 로컬 실행

```bash
cp .env.example .env   # 아래 환경 변수 표를 보고 채운다
docker compose up -d
set -a; . ./.env; set +a
./gradlew bootRun
```

`docker compose`의 데이터베이스를 쓰면 `DB_URL=jdbc:postgresql://localhost:5432/mirisallim`이다. 환경 변수에 빈 값을 넣으면 기본값 대신 빈 값이 쓰인다. 그래서 `TRUSTED_PROXIES`와, 카카오 로그인을 끈 경우의 `PUBLIC_APP_ORIGIN`, `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET` 말고는 `.env`의 값을 비워 두지 않는다.

### 화면과 함께 실행

1. 이 백엔드를 위 방법으로 8080 포트에 띄운다. HTTPS가 아닌 로컬에서 쿠키가 저장되지 않으면 `MIRISALLIM_LIGHT_COOKIESECURE=false`를 더한다. 운영에서는 쓰지 않는다.
2. 저장소 루트에서 `npm --workspace @mirisallim/frontend run dev`를 실행한다. 화면은 `/api/v1/light/` 요청을 8080으로 보낸다. 다른 주소를 쓰려면 `MIRISALLIM_LIGHT_API_PROXY_TARGET`을 바꾼다.
3. 로그인과 Deep 화면까지 보려면 `apps/backend`도 8000 포트에 띄운다.

API를 바꾸면 `openapi.json`을 갱신하고(`./gradlew test --tests '*OpenApiContractIT' -Dopenapi.update=true`), 화면 타입도 `npm --workspace @mirisallim/frontend run api:generate`로 다시 만든다.

## 환경 변수

| 이름 | 필수 | 설명 |
|---|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | 예 | PostgreSQL 접속 정보 |
| `TOKEN_PEPPER` | 예 | 참여자 토큰, 계정 세션 토큰, 로그인 상태, 멱등성 키, 속도 제한 주체(IP, 초대 코드)를 HMAC-SHA256으로 해시할 때 쓰는 비밀값. 32자 이상이 아니면 시작하지 않는다. 바꾸면 저장된 해시가 모두 맞지 않게 되어 기존 참여자 쿠키와 로그인이 모두 무효가 된다. |
| `TRUSTED_PROXIES` | 아니오 | `X-Forwarded-For`를 믿을 프록시의 IP 또는 CIDR, 쉼표로 구분. 비우면 헤더를 무시하고 소켓 주소를 클라이언트 IP로 쓴다. 속도 제한이 이 IP를 기준으로 하므로 프록시 뒤에서는 반드시 채운다. |
| `ALLOWED_ORIGINS` | 아니오 | 상태를 바꾸는 요청(POST, PUT, PATCH, DELETE)에 허용할 `Origin`, 쉼표로 구분. 기본값은 `http://localhost:5173,http://127.0.0.1:5173` |
| `KAKAO_LOGIN_ENABLED` | 아니오 | `true`면 카카오 로그인을 연다. 기본값은 `false`이고, 이때 로그인 경로 둘은 404다. |
| `PUBLIC_APP_ORIGIN` | 카카오를 켤 때 | 사용자가 보는 앱 주소. 콜백 주소와 로그인 뒤 이동 주소를 이 값으로 만든다. `https://app.example`처럼 끝 슬래시와 경로 없이 쓴다. |
| `KAKAO_REST_API_KEY`, `KAKAO_CLIENT_SECRET` | 카카오를 켤 때 | 카카오 앱의 REST API 키와 client secret. 카카오를 켰는데 이 값이나 `PUBLIC_APP_ORIGIN`이 잘못되면 시작하지 않는다. |
| `OPENAPI_ENABLED` | 아니오 | `true`면 `/v3/api-docs`를 연다. 기본값은 `false` |

만료된 Light 세션, 인증 세션, 로그인 상태, 멱등성 기록과 지난 속도 제한 카운터는 매시 17분에 지운다(`mirisallim.cleanup.cron`). 만료 차단은 API가 요청마다 하므로 정리가 늦어도 만료된 세션은 열리지 않는다.

## Light API

참여자 인증은 HttpOnly 쿠키 `mrs_participant`(경로 `/api/v1/light`, `SameSite=Lax`)로 한다. 세션 생성과 초대 참여가 이 쿠키를 내려 준다. 요청·응답 스키마와 오류 코드의 원본은 `openapi.json`이다.

| 메서드 | 경로 | 인증 | 설명 |
|---|---|---|---|
| GET | `/api/v1/light/questions?version=light-v1` | 없음 | 질문 세트 |
| POST | `/api/v1/light/sessions` | 없음 | 세션 생성. `Idempotency-Key` 필수 |
| GET | `/api/v1/light/me/session` | 쿠키 | 내 세션 조회 |
| GET | `/api/v1/light/invitations/{code}` | 없음 | 초대 코드 조회 |
| POST | `/api/v1/light/invitations/{code}/join` | 없음 | 초대 참여. `Idempotency-Key` 선택 |
| GET | `/api/v1/light/sessions/{id}/me/input` | 쿠키 | 내 답 조회 |
| PATCH | `/api/v1/light/sessions/{id}/me/input` | 쿠키 | 답 자동 저장 |
| POST | `/api/v1/light/sessions/{id}/me/submit` | 쿠키 | 제출. `Idempotency-Key` 선택 |
| GET | `/api/v1/light/sessions/{id}/status` | 쿠키 | 상대 참여·완료 상태 |
| GET | `/api/v1/light/sessions/{id}/result` | 쿠키 | 둘 다 제출하기 전에는 `waiting`, 이후 `ready`와 결과 |

만료된 세션의 참여자 API는 410, 만료된 초대 코드는 없는 코드와 같은 404다.

## 인증 API

계정 인증은 HttpOnly 쿠키 `mrs_account`(경로 `/api/v1`, `SameSite=Lax`, 발급 후 7일 고정)로 한다. Light 참여자 쿠키와는 서로 통하지 않는다.

| 메서드 | 경로 | 인증 | 설명 |
|---|---|---|---|
| GET | `/api/v1/auth/kakao/start?returnTo=` | 없음 | 카카오 로그인으로 이동 |
| GET | `/api/v1/auth/kakao/callback` | 로그인 상태 | 로그인을 마치고 `returnTo`로 이동. 실패하면 `/login?error=<코드>` |
| GET | `/api/v1/auth/me` | 쿠키 | 내 계정. 로그인하지 않았거나 만료됐으면 401 |
| GET | `/api/v1/auth/providers` | 없음 | 쓸 수 있는 로그인 방법 |
| POST | `/api/v1/auth/logout` | 없음 | 이 기기의 세션을 폐기. 로그인하지 않았어도 204 |

- start와 callback은 컨트롤러가 아니라 보안 필터가 처리하므로 `openapi.json`에 없다.
- 카카오 앱에는 콜백 주소 `<PUBLIC_APP_ORIGIN>/api/v1/auth/kakao/callback`을 등록한다.
- `returnTo`는 `/`, `/me`, `/deep`, `/deep/` 아래 경로만 받고(각 구간은 영문, 숫자, `-`, `_`, 끝 슬래시 없음) 나머지는 `/`로 바꾼다.
- 실패 코드는 `LOGIN_CANCELLED`, `LOGIN_RESTART_REQUIRED`, `PROVIDER_UNAVAILABLE`, `RATE_LIMITED`다. 돌아갈 주소를 알면 `returnTo`도 함께 붙는다.
- 로그인 상태는 10분 동안 한 번만 쓸 수 있고, 시작한 브라우저의 쿠키 `mrs_oauth_browser`가 있어야 한다. 한 브라우저에서 로그인을 두 번 시작하면 나중 것만 유효하다.
- IP마다 10분에 시작 20회, 콜백 40회까지 받는다.

## 빌드와 테스트

```bash
./gradlew build
```

포맷 검사(Spotless), 모든 테스트(통합 테스트는 클래스 이름이 `IT`로 끝난다), JaCoCo 리포트가 포함된다. 포맷을 고치려면 `./gradlew spotlessApply`를 실행한다.
