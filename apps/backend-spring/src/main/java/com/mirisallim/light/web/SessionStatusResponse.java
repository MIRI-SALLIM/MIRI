package com.mirisallim.light.web;

import com.mirisallim.light.application.LightStatusService.StatusSnapshot;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record SessionStatusResponse(
    boolean meCompleted,
    boolean partnerJoined,
    boolean partnerCompleted,
    @Nullable Instant partnerNudgedAt,
    Instant expiresAt) {

  static SessionStatusResponse from(StatusSnapshot status) {
    return new SessionStatusResponse(
        status.meCompleted(),
        status.partnerJoined(),
        status.partnerCompleted(),
        status.partnerNudgedAt(),
        status.expiresAt());
  }
}
