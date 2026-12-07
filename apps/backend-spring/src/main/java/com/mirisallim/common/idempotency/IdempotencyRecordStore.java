package com.mirisallim.common.idempotency;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// Every method commits on its own so that a claim is visible to a concurrent request before the
// action starts, and a stored response survives whatever the action's caller does next.
@Component
class IdempotencyRecordStore {

  enum State {
    IN_PROGRESS,
    COMPLETED
  }

  record StoredRecord(String requestHash, State state, String responseBody) {}

  private final JdbcClient jdbc;

  IdempotencyRecordStore(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public boolean claim(
      String subject,
      String operation,
      String keyHash,
      String requestHash,
      Instant now,
      Instant leaseEnd) {
    int claimed =
        jdbc.sql(
                """
                INSERT INTO idempotency_records
                    (subject, operation, key_hash, request_hash, state, response_body, expires_at)
                VALUES (:subject, :operation, :keyHash, :requestHash, 'IN_PROGRESS', NULL, :leaseEnd)
                ON CONFLICT (subject, operation, key_hash) DO UPDATE
                SET request_hash = EXCLUDED.request_hash,
                    state = 'IN_PROGRESS',
                    response_body = NULL,
                    expires_at = EXCLUDED.expires_at
                WHERE idempotency_records.expires_at <= :now
                """)
            .param("subject", subject)
            .param("operation", operation)
            .param("keyHash", keyHash)
            .param("requestHash", requestHash)
            .param("leaseEnd", utc(leaseEnd))
            .param("now", utc(now))
            .update();
    return claimed == 1;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public Optional<StoredRecord> find(String subject, String operation, String keyHash) {
    return jdbc.sql(
            """
            SELECT request_hash, state, response_body::text AS response_body
            FROM idempotency_records
            WHERE subject = :subject AND operation = :operation AND key_hash = :keyHash
            """)
        .param("subject", subject)
        .param("operation", operation)
        .param("keyHash", keyHash)
        .query((rs, row) ->
            new StoredRecord(
                rs.getString("request_hash"),
                State.valueOf(rs.getString("state")),
                rs.getString("response_body")))
        .optional();
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void complete(
      String subject, String operation, String keyHash, String responseBody, Instant expiresAt) {
    jdbc.sql(
            """
            UPDATE idempotency_records
            SET state = 'COMPLETED', response_body = CAST(:body AS jsonb), expires_at = :expiresAt
            WHERE subject = :subject AND operation = :operation AND key_hash = :keyHash
            """)
        .param("body", responseBody)
        .param("expiresAt", utc(expiresAt))
        .param("subject", subject)
        .param("operation", operation)
        .param("keyHash", keyHash)
        .update();
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void release(String subject, String operation, String keyHash) {
    jdbc.sql(
            """
            DELETE FROM idempotency_records
            WHERE subject = :subject AND operation = :operation AND key_hash = :keyHash
              AND state = 'IN_PROGRESS'
            """)
        .param("subject", subject)
        .param("operation", operation)
        .param("keyHash", keyHash)
        .update();
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
