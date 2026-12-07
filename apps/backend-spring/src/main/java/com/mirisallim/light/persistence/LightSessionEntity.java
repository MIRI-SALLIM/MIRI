package com.mirisallim.light.persistence;

import com.mirisallim.light.domain.LightComparison;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "light_sessions")
public class LightSessionEntity {

  public enum Status {
    COLLECTING,
    READY
  }

  @Id private UUID id;

  @JdbcTypeCode(SqlTypes.CHAR)
  private String inviteCode;

  private String questionSetVersion;

  @Enumerated(EnumType.STRING)
  private Status status;

  private Instant createdAt;

  private Instant expiresAt;

  private String creatorKeyHash;

  private Instant readyAt;

  @JdbcTypeCode(SqlTypes.JSON)
  private LightComparison cachedResult;

  protected LightSessionEntity() {}

  public LightSessionEntity(
      UUID id,
      String inviteCode,
      String questionSetVersion,
      String creatorKeyHash,
      Instant createdAt,
      Instant expiresAt) {
    this.id = id;
    this.inviteCode = inviteCode;
    this.questionSetVersion = questionSetVersion;
    this.status = Status.COLLECTING;
    this.creatorKeyHash = creatorKeyHash;
    this.createdAt = createdAt;
    this.expiresAt = expiresAt;
  }

  public boolean expiredAt(Instant now) {
    return !expiresAt.isAfter(now);
  }

  public void markReady(LightComparison result, Instant readyAt) {
    this.status = Status.READY;
    this.cachedResult = result;
    this.readyAt = readyAt;
  }

  public UUID getId() {
    return id;
  }

  public String getInviteCode() {
    return inviteCode;
  }

  public String getQuestionSetVersion() {
    return questionSetVersion;
  }

  public Status getStatus() {
    return status;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }

  public Instant getReadyAt() {
    return readyAt;
  }

  public LightComparison getCachedResult() {
    return cachedResult;
  }
}
