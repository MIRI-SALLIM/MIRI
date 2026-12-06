package com.mirisallim.light.application;

import com.mirisallim.light.domain.ViewerResult;
import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LightResultService {

  // Waiting carries nothing about the partner beyond whether they finished, so no caller can
  // reveal answers before both have submitted.
  public sealed interface Outcome permits Waiting, Ready {}

  public record Waiting(boolean partnerCompleted) implements Outcome {}

  public record Ready(ViewerResult result) implements Outcome {}

  private final LightAccess access;
  private final LightParticipantRepository participants;

  public LightResultService(LightAccess access, LightParticipantRepository participants) {
    this.access = access;
    this.participants = participants;
  }

  @Transactional(readOnly = true)
  public Outcome result(AuthenticatedParticipant participant, UUID sessionId) {
    LightSessionEntity session = access.requireOwnActive(participant, sessionId, false);
    if (session.getStatus() != LightSessionEntity.Status.READY) {
      boolean partnerCompleted =
          participants
              .findBySessionIdAndRole(sessionId, participant.role().other())
              .map(LightParticipantEntity::getCompletedAt)
              .isPresent();
      return new Waiting(partnerCompleted);
    }
    return new Ready(session.getCachedResult().forViewer(participant.role()));
  }
}
