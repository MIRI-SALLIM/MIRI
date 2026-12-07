package com.mirisallim.light.web;

import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightStatusService;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light/sessions/{id}")
class LightStatusController {

  private final LightStatusService statuses;

  LightStatusController(LightStatusService statuses) {
    this.statuses = statuses;
  }

  @GetMapping("/status")
  SessionStatusResponse status(
      @PathVariable UUID id,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return SessionStatusResponse.from(statuses.status(participant, id));
  }
}
