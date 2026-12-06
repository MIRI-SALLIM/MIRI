package com.mirisallim.light.web.security;

import com.mirisallim.light.application.AuthenticatedParticipant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;

final class ParticipantTokenAuthentication extends AbstractAuthenticationToken {

  private @Nullable String token;
  private final @Nullable AuthenticatedParticipant participant;

  private ParticipantTokenAuthentication(
      @Nullable String token, @Nullable AuthenticatedParticipant participant) {
    super(List.of());
    this.token = token;
    this.participant = participant;
    setAuthenticated(participant != null);
  }

  static ParticipantTokenAuthentication unauthenticated(String token) {
    return new ParticipantTokenAuthentication(token, null);
  }

  static ParticipantTokenAuthentication authenticated(AuthenticatedParticipant participant) {
    return new ParticipantTokenAuthentication(null, participant);
  }

  @Override
  public @Nullable String getCredentials() {
    return token;
  }

  @Override
  public @Nullable AuthenticatedParticipant getPrincipal() {
    return participant;
  }

  @Override
  public void eraseCredentials() {
    super.eraseCredentials();
    token = null;
  }
}
