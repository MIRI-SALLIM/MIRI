package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.UserSessionService;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

final class AccountTokenAuthenticationProvider implements AuthenticationProvider {

  private final UserSessionService sessions;

  AccountTokenAuthenticationProvider(UserSessionService sessions) {
    this.sessions = sessions;
  }

  @Override
  public Authentication authenticate(Authentication authentication) {
    String token = (String) authentication.getCredentials();
    return sessions
        .authenticate(token)
        .map(AccountTokenAuthentication::authenticated)
        .orElseThrow(() -> new BadCredentialsException("unknown account token"));
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return AccountTokenAuthentication.class.isAssignableFrom(authentication);
  }
}
