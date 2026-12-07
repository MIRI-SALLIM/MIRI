package com.mirisallim.light.web;

import com.mirisallim.light.application.LightStatusService.StatusSnapshot;
import java.time.Instant;

public record SessionStatusResponse(
    boolean meCompleted, boolean partnerJoined, boolean partnerCompleted, Instant expiresAt) {

  static SessionStatusResponse from(StatusSnapshot status) {
    return new SessionStatusResponse(
        status.meCompleted(),
        status.partnerJoined(),
        status.partnerCompleted(),
        status.expiresAt());
  }
}
