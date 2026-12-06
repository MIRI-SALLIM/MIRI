package com.mirisallim.light.application;

import com.mirisallim.common.security.SecureTokens;
import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.light.application.LightSessionService.IssuedSession;
import com.mirisallim.light.domain.InviteCodes;
import com.mirisallim.light.domain.Role;
import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import com.mirisallim.light.persistence.LightSessionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LightInvitationService {

  public record InvitationSnapshot(Instant expiresAt) {}

  private final LightSessionRepository sessions;
  private final LightParticipantRepository participants;
  private final TokenHasher tokenHasher;
  private final SecureTokens secureTokens;
  private final TransactionTemplate transactions;
  private final Clock clock;

  public LightInvitationService(
      LightSessionRepository sessions,
      LightParticipantRepository participants,
      TokenHasher tokenHasher,
      SecureTokens secureTokens,
      TransactionTemplate transactions,
      Clock clock) {
    this.sessions = sessions;
    this.participants = participants;
    this.tokenHasher = tokenHasher;
    this.secureTokens = secureTokens;
    this.transactions = transactions;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public InvitationSnapshot lookup(String rawCode) {
    LightSessionEntity session = requireOpen(rawCode);
    if (participants.existsBySessionIdAndRole(session.getId(), Role.B)) {
      throw unavailable();
    }
    return new InvitationSnapshot(session.getExpiresAt());
  }

  public IssuedSession join(
      String rawCode, @Nullable String idempotencyKey, Optional<AuthenticatedParticipant> current) {
    String keyHash =
        idempotencyKey == null || idempotencyKey.isBlank()
            ? null
            : tokenHasher.hash(idempotencyKey);
    try {
      return transactions.execute(status -> joinOrReissue(rawCode, keyHash, current));
    } catch (DataIntegrityViolationException e) {
      // Another join filled the slot between our empty-slot check and our insert.
      throw new LightException(LightError.LIGHT_SLOT_TAKEN);
    }
  }

  private IssuedSession joinOrReissue(
      String rawCode, @Nullable String keyHash, Optional<AuthenticatedParticipant> current) {
    LightSessionEntity session = requireOpen(rawCode);
    Optional<Role> currentRole =
        current
            .filter(participant -> participant.sessionId().equals(session.getId()))
            .map(AuthenticatedParticipant::role);
    if (currentRole.isPresent()) {
      if (currentRole.get() == Role.A) {
        throw new LightException(LightError.SELF_INVITATION);
      }
      return new IssuedSession(LightSessionService.snapshot(session, Role.B), null);
    }

    String token = secureTokens.newToken();
    if (participants.existsBySessionIdAndRole(session.getId(), Role.B)) {
      reissue(session.getId(), keyHash, token);
    } else {
      participants.saveAndFlush(
          new LightParticipantEntity(
              UUID.randomUUID(),
              session.getId(),
              Role.B,
              tokenHasher.hash(token),
              keyHash,
              clock.instant().truncatedTo(ChronoUnit.MICROS)));
    }
    return new IssuedSession(LightSessionService.snapshot(session, Role.B), token);
  }

  // The reissue rewrites the whole participant row, so it reads that row only after taking the
  // session lock submit and nudge hold. A first join takes no lock: the unique slot decides a race
  // and the loser gets LIGHT_SLOT_TAKEN.
  private void reissue(UUID sessionId, @Nullable String keyHash, String token) {
    sessions.findByIdForUpdate(sessionId).orElseThrow(LightInvitationService::unavailable);
    LightParticipantEntity partner =
        participants.findBySessionIdAndRole(sessionId, Role.B).orElseThrow();
    if (keyHash == null || !keyHash.equals(partner.getJoinKeyHash())) {
      throw unavailable();
    }
    partner.replaceToken(tokenHasher.hash(token));
  }

  // Malformed, unknown and expired codes answer the same 404 as a taken slot, so the response
  // never tells a guesser which codes are live.
  private LightSessionEntity requireOpen(String rawCode) {
    return InviteCodes.normalize(rawCode)
        .flatMap(sessions::findByInviteCode)
        .filter(session -> !session.expiredAt(clock.instant()))
        .orElseThrow(LightInvitationService::unavailable);
  }

  private static LightException unavailable() {
    return new LightException(LightError.INVITATION_UNAVAILABLE);
  }
}
