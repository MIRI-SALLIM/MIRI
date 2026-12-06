package com.mirisallim.light.web;

import com.mirisallim.light.application.LightSessionService.SessionSnapshot;
import java.time.Instant;
import java.util.UUID;

public record SessionResponse(
    UUID id,
    String invitationCode,
    String myRole,
    String status,
    Instant createdAt,
    Instant expiresAt) {

  static SessionResponse from(SessionSnapshot session) {
    return new SessionResponse(
        session.id(),
        session.inviteCode(),
        session.myRole().name(),
        session.ready() ? "ready" : "collecting",
        session.createdAt(),
        session.expiresAt());
  }
}
