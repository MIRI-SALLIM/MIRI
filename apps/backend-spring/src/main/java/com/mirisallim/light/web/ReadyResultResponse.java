package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent;
import com.mirisallim.light.domain.ViewerResult;
import io.swagger.v3.oas.annotations.media.Schema;

public record ReadyResultResponse(
    @Schema(allowableValues = "ready") String status, LightResultView result)
    implements LightResultResponse {

  static ReadyResultResponse ready(ViewerResult result, LightContent content) {
    return new ReadyResultResponse("ready", LightResultView.from(result, content));
  }
}
