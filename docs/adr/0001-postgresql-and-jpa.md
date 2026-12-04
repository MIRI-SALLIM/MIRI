# 0001. PostgreSQL과 JPA

## 상태

승인됨 (2026-12-05)

## 배경

이 서비스의 핵심은 두 사람의 제출, 결과 공개, 합의 확정처럼 여러 행을 한 번에 바꾸는 상태 변경이다. 동시 제출과 중복 참여는 애플리케이션 코드가 아니라 DB 제약과 잠금으로 막고 싶다. 기존 Python 백엔드는 MongoDB를 쓴다. 근거는 [설계 문서](../superpowers/specs/2026-12-05-spring-backend-design.md) §5, §6이다.

## 결정

PostgreSQL 16과 Spring Data JPA를 쓴다. 스키마의 원본은 Flyway SQL 마이그레이션이고, Hibernate는 `ddl-auto=validate`로 엔티티와 스키마가 맞는지 검증만 한다.

## 검토한 대안

- MongoDB 유지. 유니크 인덱스와 다중 문서 트랜잭션은 있지만 외래 키, CHECK 제약, `SELECT ... FOR UPDATE` 같은 행 잠금이 없어 불변식을 코드로 지켜야 한다. 처음부터 다시 만들므로(0002) 기존 데이터를 이어받을 이유도 없다.

## 결과

- 트랜잭션, 행 잠금, 유니크와 CHECK 제약으로 정합성을 DB에서 강제하고 테스트로 증명할 수 있다.
- 스키마를 바꿀 때마다 마이그레이션 파일을 새로 쓴다. 적용된 마이그레이션은 고칠 수 없다.
- 통합 테스트는 Testcontainers로 실제 PostgreSQL을 띄우므로 Docker가 필요하고 테스트가 느려진다.
- PostgreSQL에는 TTL이 없어 만료 데이터는 스케줄러가 지운다(§8).
- 지연 로딩 예외를 숨기지 않도록 `open-in-view=false`로 두어, 필요한 연관은 트랜잭션 안에서 명시적으로 읽는다.
