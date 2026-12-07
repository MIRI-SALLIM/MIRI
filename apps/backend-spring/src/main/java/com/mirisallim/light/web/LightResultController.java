package com.mirisallim.light.web;

import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightContent;
import com.mirisallim.light.application.LightResultService;
import com.mirisallim.light.application.LightResultService.Ready;
import com.mirisallim.light.application.LightResultService.Waiting;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LightResultController {

  private final LightResultService results;
  private final LightContent content;

  LightResultController(LightResultService results, LightContent content) {
    this.results = results;
    this.content = content;
  }

  @GetMapping("/api/v1/light/sessions/{id}/result")
  LightResultResponse result(
      @PathVariable UUID id,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return switch (results.result(participant, id)) {
      case Waiting waiting -> WaitingResultResponse.waiting(waiting.partnerCompleted());
      case Ready ready -> ReadyResultResponse.ready(ready.result(), content);
    };
  }
}
