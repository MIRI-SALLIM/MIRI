package com.mirisallim.light.web;

import java.time.Instant;

public record SubmitResponse(String status, Instant completedAt) {

  static SubmitResponse submitted(Instant completedAt) {
    return new SubmitResponse("submitted", completedAt);
  }
}
