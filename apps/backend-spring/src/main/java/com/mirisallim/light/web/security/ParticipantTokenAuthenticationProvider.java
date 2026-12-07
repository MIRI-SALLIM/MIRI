package com.mirisallim.light.web.security;

import com.mirisallim.light.application.ParticipantAuthenticator;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

final class ParticipantTokenAuthenticationProvider implements AuthenticationProvider {

  private final ParticipantAuthenticator authenticator;

  ParticipantTokenAuthenticationProvider(ParticipantAuthenticator authenticator) {
    this.authenticator = authenticator;
  }

  @Override
  public Authentication authenticate(Authentication authentication) {
    String token = (String) authentication.getCredentials();
    return authenticator
        .authenticate(token)
        .map(ParticipantTokenAuthentication::authenticated)
        .orElseThrow(() -> new BadCredentialsException("unknown participant token"));
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return ParticipantTokenAuthentication.class.isAssignableFrom(authentication);
  }
}
