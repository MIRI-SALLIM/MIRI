package com.mirisallim.common.cleanup;

import static org.assertj.core.api.Assertions.assertThat;

import com.mirisallim.light.application.LightCleanupJob;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class CleanupJobIT {

  @Autowired CommonCleanupJob commonCleanup;
  @Autowired LightCleanupJob lightCleanup;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired ApplicationContext context;

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void purgesExpiredLightSessionsWithChildren() {
    Instant now = clock.instant();
    UUID expired = insertSessionWithParticipant(now.plus(Duration.ofHours(1)));
    UUID live = insertSessionWithParticipant(now.plus(Duration.ofDays(7)));

    clock.advance(Duration.ofHours(1));
    lightCleanup.purge();

    assertThat(sessionRows(expired)).isZero();
    assertThat(participantRows(expired)).isZero();
    assertThat(answerRows(expired)).isZero();
    assertThat(sessionRows(live)).isOne();
    assertThat(participantRows(live)).isOne();
    assertThat(answerRows(live)).isOne();
  }

  @Test
  void purgesOldCountersAndExpiredIdempotencyRecords() {
    Instant now = clock.instant();
    String prefix = "cleanup-" + UUID.randomUUID() + ":";
    insertCounter(prefix + "old", now.minus(Duration.ofDays(1)).minusSeconds(1));
    insertCounter(prefix + "recent", now.minus(Duration.ofDays(1)));
    String subject = "cleanup-" + UUID.randomUUID();
    insertIdempotencyRecord(subject, "expired", now);
    insertIdempotencyRecord(subject, "live", now.plusSeconds(1));

    commonCleanup.purge();

    assertThat(
            jdbc.sql("select bucket_key from rate_limit_counters where bucket_key like :prefix")
                .param("prefix", prefix + "%")
                .query(String.class)
                .list())
        .containsExactly(prefix + "recent");
    assertThat(
            jdbc.sql("select key_hash from idempotency_records where subject = :subject")
                .param("subject", subject)
                .query(String.class)
                .list())
        .containsExactly("live");
  }

  @Test
  void schedulingIsOffInTests() {
    assertThat(context.getBeanNamesForType(SchedulingConfig.class)).isEmpty();
  }

  private UUID insertSessionWithParticipant(Instant expiresAt) {
    UUID sessionId = UUID.randomUUID();
    UUID participantId = UUID.randomUUID();
    jdbc.sql(
            """
            INSERT INTO light_sessions
                (id, invite_code, question_set_version, status, created_at, expires_at)
            VALUES (:id, :code, 'light-v1', 'COLLECTING', :createdAt, :expiresAt)
            """)
        .param("id", sessionId)
        .param("code", sessionId.toString().substring(0, 6).toUpperCase())
        .param("createdAt", utc(clock.instant()))
        .param("expiresAt", utc(expiresAt))
        .update();
    jdbc.sql(
            """
            INSERT INTO light_participants (id, session_id, role, token_hash, created_at)
            VALUES (:id, :sessionId, 'A', :tokenHash, :createdAt)
            """)
        .param("id", participantId)
        .param("sessionId", sessionId)
        .param("tokenHash", "hash-" + participantId)
        .param("createdAt", utc(clock.instant()))
        .update();
    jdbc.sql(
            """
            INSERT INTO light_answers (participant_id, question_index, answer_value, guess_value)
            VALUES (:participantId, 0, 1, 2)
            """)
        .param("participantId", participantId)
        .update();
    return sessionId;
  }

  private void insertCounter(String bucketKey, Instant windowStart) {
    jdbc.sql(
            """
            INSERT INTO rate_limit_counters (bucket_key, window_start, count)
            VALUES (:bucketKey, :windowStart, 1)
            """)
        .param("bucketKey", bucketKey)
        .param("windowStart", utc(windowStart))
        .update();
  }

  private void insertIdempotencyRecord(String subject, String keyHash, Instant expiresAt) {
    jdbc.sql(
            """
            INSERT INTO idempotency_records
                (subject, operation, key_hash, request_hash, state, expires_at)
            VALUES (:subject, 'test.cleanup', :keyHash, '', 'COMPLETED', :expiresAt)
            """)
        .param("subject", subject)
        .param("keyHash", keyHash)
        .param("expiresAt", utc(expiresAt))
        .update();
  }

  private int sessionRows(UUID sessionId) {
    return count("select count(*) from light_sessions where id = :id", sessionId);
  }

  private int participantRows(UUID sessionId) {
    return count("select count(*) from light_participants where session_id = :id", sessionId);
  }

  private int answerRows(UUID sessionId) {
    return count(
        """
        select count(*) from light_answers a
        join light_participants p on p.id = a.participant_id
        where p.session_id = :id
        """,
        sessionId);
  }

  private int count(String sql, UUID sessionId) {
    return jdbc.sql(sql).param("id", sessionId).query(Integer.class).single();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
