package com.mirisallim.identity.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

// Read only. AuthSessionRepository.insert writes the row.
@Entity
@Table(name = "auth_sessions")
public class AuthSessionEntity {

  @Id private String tokenHash;

  private UUID userId;

  private Instant issuedAt;

  private Instant expiresAt;

  protected AuthSessionEntity() {}
}
