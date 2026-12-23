package com.mirisallim.identity.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mirisallim.support.PostgresContainerConfig;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresContainerConfig.class)
class IdentitySchemaIT {

  private static final OffsetDateTime NOW =
      Instant.parse("2026-12-01T00:00:00Z").atOffset(ZoneOffset.UTC);

  @Autowired JdbcClient jdbc;

  @Test
  void sameProviderAccountCannotBeStoredTwice() {
    String accountId = UUID.randomUUID().toString();
    insertUser("kakao", accountId);

    assertThatThrownBy(() -> insertUser("kakao", accountId))
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void deletingUserRemovesSessions() {
    UUID deleted = insertUser("kakao", UUID.randomUUID().toString());
    UUID kept = insertUser("kakao", UUID.randomUUID().toString());
    insertSession(deleted);
    insertSession(kept);

    jdbc.sql("DELETE FROM users WHERE id = :id").param("id", deleted).update();

    assertThat(sessionsOf(deleted)).isZero();
    assertThat(sessionsOf(kept)).isOne();
  }

  @Test
  void unknownProviderIsRejected() {
    assertThatThrownBy(() -> insertUser("naver", UUID.randomUUID().toString()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private UUID insertUser(String provider, String accountId) {
    UUID id = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO users (id, provider, provider_user_id, created_at)
            VALUES (:id, :provider, :accountId, :now)
            """)
        .param("id", id)
        .param("provider", provider)
        .param("accountId", accountId)
        .param("now", NOW)
        .update();
    return id;
  }

  private void insertSession(UUID userId) {
    jdbc.sql(
            """
            INSERT INTO auth_sessions (token_hash, user_id, issued_at, expires_at)
            VALUES (:hash, :userId, :now, :expiresAt)
            """)
        .param("hash", "hash-" + UUID.randomUUID())
        .param("userId", userId)
        .param("now", NOW)
        .param("expiresAt", NOW.plusDays(7))
        .update();
  }

  private int sessionsOf(UUID userId) {
    return jdbc.sql("SELECT count(*) FROM auth_sessions WHERE user_id = :id")
        .param("id", userId)
        .query(Integer.class)
        .single();
  }
}
