package com.mirisallim.light.persistence;

import com.mirisallim.light.domain.Role;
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
@Table(name = "light_participants")
public class LightParticipantEntity {

  @Id private UUID id;

  private UUID sessionId;

  @Enumerated(EnumType.STRING)
  @JdbcTypeCode(SqlTypes.CHAR)
  private Role role;

  private String tokenHash;

  private String joinKeyHash;

  private Instant createdAt;

  private Instant completedAt;

  private Instant lastNudgedAt;

  protected LightParticipantEntity() {}

  public LightParticipantEntity(
      UUID id, UUID sessionId, Role role, String tokenHash, String joinKeyHash, Instant createdAt) {
    this.id = id;
    this.sessionId = sessionId;
    this.role = role;
    this.tokenHash = tokenHash;
    this.joinKeyHash = joinKeyHash;
    this.createdAt = createdAt;
  }

  public void replaceToken(String tokenHash) {
    this.tokenHash = tokenHash;
  }

  public void complete(Instant completedAt) {
    this.completedAt = completedAt;
  }

  public UUID getId() {
    return id;
  }

  public UUID getSessionId() {
    return sessionId;
  }

  public Role getRole() {
    return role;
  }

  public String getJoinKeyHash() {
    return joinKeyHash;
  }

  public Instant getCreatedAt() {
    return createdAt;
  }

  public Instant getCompletedAt() {
    return completedAt;
  }

  public Instant getLastNudgedAt() {
    return lastNudgedAt;
  }
}
