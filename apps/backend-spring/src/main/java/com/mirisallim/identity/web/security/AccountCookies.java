package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.IdentityProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AccountCookies {

  public static final String NAME = "mrs_account";
  private static final String PATH = "/api/v1";

  private final IdentityProperties properties;
  private final Clock clock;

  public AccountCookies(IdentityProperties properties, Clock clock) {
    this.properties = properties;
    this.clock = clock;
  }

  public ResponseCookie issue(String token, Instant expiresAt) {
    return cookie(token, Duration.between(clock.instant(), expiresAt));
  }

  public ResponseCookie clear() {
    return cookie("", Duration.ZERO);
  }

  private ResponseCookie cookie(String value, Duration maxAge) {
    return ResponseCookie.from(NAME, value)
        .httpOnly(true)
        .secure(properties.cookieSecure())
        .sameSite("Lax")
        .path(PATH)
        .maxAge(maxAge)
        .build();
  }
}
