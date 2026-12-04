# 0007. 헥사고날 아키텍처를 쓰지 않음

## 상태

승인됨 (2026-12-05)

## 배경

점수 계산, 현금흐름, 합의 상태 전이 같은 규칙은 Spring과 DB 없이 단위 테스트하고 싶다. 반면 기능은 `identity`, `light`, `deep` 셋이고 저장소는 PostgreSQL 하나뿐이다. 면접에서 방어할 수 없는 과설계는 피한다(§3). 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §5, §7이다.

## 결정

기능별 패키지(`common`, `identity`, `light`, `deep`) 아래에 `domain`, `application`, `web`, `persistence` 계층을 둔다. `domain`은 순수 Java이고 Spring, JPA, Hibernate를 import하지 않는다. `application`은 Spring Data 리포지토리를 직접 쓰며 포트 인터페이스를 두지 않는다. 엔티티와 도메인 모델 사이의 매핑 계층도 두지 않는다. `ArchitectureRules`의 ArchUnit 규칙 네 개가 빌드에서 이 의존 방향을 강제한다.

## 검토한 대안

- 헥사고날 풀세트. 모든 외부 의존을 포트와 어댑터로 감싸면 구현이 하나뿐인 인터페이스와 매핑 코드가 늘어난다.
- 헥사고날 라이트(저장소만 포트). 저장소 인터페이스가 Spring Data 메서드를 그대로 옮겨 적는 한 겹이 된다.

## 결과

- 계층이 얇고, 의존 규칙을 어기면 `./gradlew build`가 실패한다.
- `application`이 Spring Data에 묶여 있어 유스케이스 테스트는 실제 DB(Testcontainers)로 한다.
- 저장 기술을 바꾸면 `application`도 함께 고쳐야 한다.
- JPA 엔티티가 상태를 직접 가지므로, 규칙이 엔티티로 새지 않게 하는 일은 ArchUnit이 아니라 리뷰가 맡는다.
