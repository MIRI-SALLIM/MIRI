package com.mirisallim.light.web;

import io.swagger.v3.oas.annotations.media.Schema;

public record WaitingResultResponse(
    @Schema(allowableValues = "waiting") String status, boolean partnerCompleted)
    implements LightResultResponse {

  static WaitingResultResponse waiting(boolean partnerCompleted) {
    return new WaitingResultResponse("waiting", partnerCompleted);
  }
}
