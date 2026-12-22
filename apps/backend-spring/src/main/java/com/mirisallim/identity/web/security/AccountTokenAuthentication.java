package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.AuthenticatedUser;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;

final class AccountTokenAuthentication extends AbstractAuthenticationToken {

  private @Nullable String token;
  private final @Nullable AuthenticatedUser user;

  private AccountTokenAuthentication(@Nullable String token, @Nullable AuthenticatedUser user) {
    super(List.of());
    this.token = token;
    this.user = user;
    setAuthenticated(user != null);
  }

  static AccountTokenAuthentication unauthenticated(String token) {
    return new AccountTokenAuthentication(token, null);
  }

  static AccountTokenAuthentication authenticated(AuthenticatedUser user) {
    return new AccountTokenAuthentication(null, user);
  }

  @Override
  public @Nullable String getCredentials() {
    return token;
  }

  @Override
  public @Nullable AuthenticatedUser getPrincipal() {
    return user;
  }

  @Override
  public void eraseCredentials() {
    super.eraseCredentials();
    token = null;
  }
}
