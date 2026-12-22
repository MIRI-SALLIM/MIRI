package com.mirisallim.identity.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_sessions")
public class AuthSessionEntity {

  @Id private String tokenHash;

  private UUID userId;

  private Instant issuedAt;

  private Instant expiresAt;

  protected AuthSessionEntity() {}

  public AuthSessionEntity(String tokenHash, UUID userId, Instant issuedAt, Instant expiresAt) {
    this.tokenHash = tokenHash;
    this.userId = userId;
    this.issuedAt = issuedAt;
    this.expiresAt = expiresAt;
  }

  public String getTokenHash() {
    return tokenHash;
  }

  public UUID getUserId() {
    return userId;
  }

  public Instant getIssuedAt() {
    return issuedAt;
  }

  public Instant getExpiresAt() {
    return expiresAt;
  }
}
