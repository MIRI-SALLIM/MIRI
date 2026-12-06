package com.mirisallim.light.web;

import com.mirisallim.common.idempotency.IdempotencyService;
import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightAccess;
import com.mirisallim.light.application.LightInputService;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light/sessions/{id}/me")
class LightInputController {

  private final LightInputService inputs;
  private final LightAccess access;
  private final IdempotencyService idempotency;

  LightInputController(
      LightInputService inputs, LightAccess access, IdempotencyService idempotency) {
    this.inputs = inputs;
    this.access = access;
    this.idempotency = idempotency;
  }

  @GetMapping("/input")
  InputResponse input(
      @PathVariable UUID id,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return InputResponse.from(inputs.get(participant, id));
  }

  @PatchMapping("/input")
  InputResponse saveInput(
      @PathVariable UUID id,
      @Valid @RequestBody SaveInputRequest request,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return InputResponse.from(inputs.save(participant, id, request.toInput()));
  }

  // Runs outside any transaction so the recorded replay describes a committed submit.
  @PostMapping("/submit")
  SubmitResponse submit(
      @PathVariable UUID id,
      @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    access.checkOwnActive(participant, id);
    return idempotency.execute(
        participant.participantId().toString(),
        "light.submit",
        idempotencyKey,
        "",
        SubmitResponse.class,
        () -> SubmitResponse.submitted(inputs.submit(participant, id)));
  }
}
