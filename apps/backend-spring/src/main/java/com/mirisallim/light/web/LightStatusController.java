package com.mirisallim.light.web;

import com.mirisallim.common.idempotency.IdempotencyService;
import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightAccess;
import com.mirisallim.light.application.LightStatusService;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light/sessions/{id}")
class LightStatusController {

  private final LightStatusService statuses;
  private final LightAccess access;
  private final IdempotencyService idempotency;

  LightStatusController(
      LightStatusService statuses, LightAccess access, IdempotencyService idempotency) {
    this.statuses = statuses;
    this.access = access;
    this.idempotency = idempotency;
  }

  @GetMapping("/status")
  SessionStatusResponse status(
      @PathVariable UUID id,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return SessionStatusResponse.from(statuses.status(participant, id));
  }

  // Runs outside any transaction so the recorded replay describes a committed nudge.
  @PostMapping("/nudge")
  NudgeResponse nudge(
      @PathVariable UUID id,
      @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    access.checkOwnActive(participant, id);
    return idempotency.execute(
        participant.participantId().toString(),
        "light.nudge",
        idempotencyKey,
        "",
        NudgeResponse.class,
        () -> {
          statuses.nudge(participant, id);
          return NudgeResponse.sent();
        });
  }
}
