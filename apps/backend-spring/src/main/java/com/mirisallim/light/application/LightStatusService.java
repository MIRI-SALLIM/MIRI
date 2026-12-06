package com.mirisallim.light.application;

import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LightStatusService {

  private static final Duration NUDGE_INTERVAL = Duration.ofHours(24);

  public record StatusSnapshot(
      boolean meCompleted,
      boolean partnerJoined,
      boolean partnerCompleted,
      @Nullable Instant partnerNudgedAt,
      Instant expiresAt) {}

  private final LightAccess access;
  private final LightParticipantRepository participants;
  private final Clock clock;

  public LightStatusService(
      LightAccess access, LightParticipantRepository participants, Clock clock) {
    this.access = access;
    this.participants = participants;
    this.clock = clock;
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
        partner.map(LightParticipantEntity::getLastNudgedAt).orElse(null),
        session.getExpiresAt());
  }

  @Transactional
  public void nudge(AuthenticatedParticipant participant, UUID sessionId) {
    access.requireOwnActive(participant, sessionId, true);
    boolean partnerWaiting =
        partnerOf(participant).filter(partner -> partner.getCompletedAt() == null).isPresent();
    if (!partnerWaiting) {
      throw new LightException(LightError.NUDGE_TARGET_UNAVAILABLE);
    }
    Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    if (participants.markNudged(participant.participantId(), now, now.minus(NUDGE_INTERVAL)) == 0) {
      throw new LightException(LightError.NUDGE_RATE_LIMITED);
    }
  }

  private Optional<LightParticipantEntity> partnerOf(AuthenticatedParticipant participant) {
    return participants.findBySessionIdAndRole(participant.sessionId(), participant.role().other());
  }
}
