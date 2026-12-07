package com.mirisallim.common.ratelimit;

import java.time.Duration;

public record RateLimitRule(String name, int limit, Duration window) {

  public RateLimitRule {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("rate limit rule needs a name");
    }
    if (limit < 1) {
      throw new IllegalArgumentException("rate limit must allow at least one request");
    }
    if (window == null || window.toMillis() < 1) {
      throw new IllegalArgumentException("rate limit window must be positive");
    }
  }
}
