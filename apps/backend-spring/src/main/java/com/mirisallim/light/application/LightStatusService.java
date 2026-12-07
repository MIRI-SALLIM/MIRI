package com.mirisallim.light.application;

import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LightStatusService {

  public record StatusSnapshot(
      boolean meCompleted, boolean partnerJoined, boolean partnerCompleted, Instant expiresAt) {}

  private final LightAccess access;
  private final LightParticipantRepository participants;

  public LightStatusService(LightAccess access, LightParticipantRepository participants) {
    this.access = access;
    this.participants = participants;
  }

  @Transactional(readOnly = true)
  public StatusSnapshot status(AuthenticatedParticipant participant, UUID sessionId) {
    LightSessionEntity session = access.requireOwnActive(participant, sessionId, false);
    LightParticipantEntity me =
        participants
            .findById(participant.participantId())
            .orElseThrow(() -> new LightException(LightError.LIGHT_SESSION_NOT_FOUND));
    Optional<LightParticipantEntity> partner = partnerOf(participant);
    return new StatusSnapshot(
        me.getCompletedAt() != null,
        partner.isPresent(),
        partner.map(p -> p.getCompletedAt() != null).orElse(false),
        session.getExpiresAt());
  }

  private Optional<LightParticipantEntity> partnerOf(AuthenticatedParticipant participant) {
    return participants.findBySessionIdAndRole(participant.sessionId(), participant.role().other());
  }
}
