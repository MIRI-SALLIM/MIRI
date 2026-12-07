package com.mirisallim.light.application;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.light.persistence.LightParticipantRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ParticipantAuthenticator {

  private final LightParticipantRepository participants;
  private final TokenHasher tokenHasher;

  public ParticipantAuthenticator(
      LightParticipantRepository participants, TokenHasher tokenHasher) {
    this.participants = participants;
    this.tokenHasher = tokenHasher;
  }

  public Optional<AuthenticatedParticipant> authenticate(String rawToken) {
    return participants
        .findByTokenHash(tokenHasher.hash(rawToken))
        .map(found ->
            new AuthenticatedParticipant(found.getId(), found.getSessionId(), found.getRole()));
  }
}
