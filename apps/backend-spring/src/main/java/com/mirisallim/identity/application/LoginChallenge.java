package com.mirisallim.identity.application;

public record LoginChallenge(String codeVerifier, String returnTo) {

  @Override
  public String toString() {
    return "LoginChallenge[returnTo=" + returnTo + "]";
  }
}
