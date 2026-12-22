package com.mirisallim.identity.application;

import java.time.Instant;

public record IssuedLogin(String token, Instant expiresAt) {

  @Override
  public String toString() {
    return "IssuedLogin[expiresAt=" + expiresAt + "]";
  }
}
