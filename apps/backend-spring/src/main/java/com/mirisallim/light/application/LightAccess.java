package com.mirisallim.light.application;

import com.mirisallim.light.persistence.LightSessionEntity;
import com.mirisallim.light.persistence.LightSessionRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class LightAccess {

  private final LightSessionRepository sessions;
  private final Clock clock;

  public LightAccess(LightSessionRepository sessions, Clock clock) {
    this.sessions = sessions;
    this.clock = clock;
  }

  // Another session's ID answers exactly like one that does not exist, so a participant cannot
  // probe which session IDs are live.
  public LightSessionEntity requireOwnActive(
      AuthenticatedParticipant participant, UUID pathSessionId, boolean lock) {
    if (!participant.sessionId().equals(pathSessionId)) {
      throw new LightException(LightError.LIGHT_SESSION_NOT_FOUND);
    }
    LightSessionEntity session =
        (lock ? sessions.findByIdForUpdate(pathSessionId) : sessions.findById(pathSessionId))
            .orElseThrow(() -> new LightException(LightError.LIGHT_SESSION_NOT_FOUND));
    if (session.expiredAt(clock.instant())) {
      throw new LightException(LightError.SESSION_EXPIRED);
    }
    return session;
  }

  // An idempotent replay answers from the stored response without reaching a service, so callers
  // run this before the replay can happen.
  public void checkOwnActive(AuthenticatedParticipant participant, UUID pathSessionId) {
    requireOwnActive(participant, pathSessionId, false);
  }
}
