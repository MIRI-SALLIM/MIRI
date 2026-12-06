package com.mirisallim.light.web.security;

import com.mirisallim.light.application.LightProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class ParticipantCookies {

  public static final String NAME = "mrs_participant";
  private static final String PATH = "/api/v1/light";

  private final LightProperties properties;
  private final Clock clock;

  public ParticipantCookies(LightProperties properties, Clock clock) {
    this.properties = properties;
    this.clock = clock;
  }

  public ResponseCookie issue(String token, Instant expiresAt) {
    return ResponseCookie.from(NAME, token)
        .httpOnly(true)
        .secure(properties.cookieSecure())
        .sameSite("Lax")
        .path(PATH)
        .maxAge(Duration.between(clock.instant(), expiresAt))
        .build();
  }
}
