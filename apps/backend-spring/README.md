# 미리살림 백엔드 (Spring Boot)

Java 21, Spring Boot, PostgreSQL 16으로 만드는 새 백엔드다. 설계는 `docs/superpowers/specs/2026-12-05-spring-backend-design.md`에 있다.

## 사전 요구

- JDK 21
- Docker (로컬 PostgreSQL과 Testcontainers 통합 테스트에 필요)

## 로컬 실행

```bash
cp .env.example .env   # 세 값을 모두 채운다
docker compose up -d
set -a; . ./.env; set +a
./gradlew bootRun
```

`docker compose`의 데이터베이스를 쓰면 `DB_URL=jdbc:postgresql://localhost:5432/mirisallim`이다. 환경 변수에 빈 값을 넣으면 기본값 대신 빈 값이 쓰이므로 `.env`의 값을 비워 두지 않는다.

## 빌드와 테스트

```bash
./gradlew build
```

포맷 검사(Spotless), 모든 테스트(통합 테스트는 클래스 이름이 `IT`로 끝난다), JaCoCo 리포트가 포함된다. 포맷을 고치려면 `./gradlew spotlessApply`를 실행한다.
