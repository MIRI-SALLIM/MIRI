package com.mirisallim.light.application;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.security.SecureTokens;
import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.light.domain.InviteCodes;
import com.mirisallim.light.domain.Role;
import com.mirisallim.light.persistence.LightParticipantEntity;
import com.mirisallim.light.persistence.LightParticipantRepository;
import com.mirisallim.light.persistence.LightSessionEntity;
import com.mirisallim.light.persistence.LightSessionRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LightSessionService {

  private static final int INVITE_CODE_ATTEMPTS = 5;

  public record SessionSnapshot(
      UUID id,
      String inviteCode,
      Role myRole,
      boolean ready,
      Instant createdAt,
      Instant expiresAt) {}

  // A null token means the caller already holds a valid cookie for this session.
  public record IssuedSession(SessionSnapshot session, @Nullable String token) {}

  private final SecureRandom random = new SecureRandom();

  private final LightSessionRepository sessions;
  private final LightParticipantRepository participants;
  private final LightAccess access;
  private final LightContent content;
  private final LightProperties properties;
  private final TokenHasher tokenHasher;
  private final SecureTokens secureTokens;
  private final TransactionTemplate transactions;
  private final Clock clock;

  public LightSessionService(
      LightSessionRepository sessions,
      LightParticipantRepository participants,
      LightAccess access,
      LightContent content,
      LightProperties properties,
      TokenHasher tokenHasher,
      SecureTokens secureTokens,
      TransactionTemplate transactions,
      Clock clock) {
    this.sessions = sessions;
    this.participants = participants;
    this.access = access;
    this.content = content;
    this.properties = properties;
    this.tokenHasher = tokenHasher;
    this.secureTokens = secureTokens;
    this.transactions = transactions;
    this.clock = clock;
  }

  public IssuedSession create(String idempotencyKey) {
    if (idempotencyKey == null || idempotencyKey.isBlank()) {
      throw new LightException(CommonError.IDEMPOTENCY_KEY_REQUIRED);
    }
    String keyHash = tokenHasher.hash(idempotencyKey);
    try {
      return transactions.execute(status -> createOrReissue(keyHash));
    } catch (DataIntegrityViolationException e) {
      // A concurrent request with the same key committed its session first; a retry reissues it.
      throw new LightException(CommonError.IDEMPOTENCY_IN_PROGRESS);
    }
  }

  @Transactional(readOnly = true)
  public SessionSnapshot current(AuthenticatedParticipant participant) {
    LightSessionEntity session =
        access.requireOwnActive(participant, participant.sessionId(), false);
    return snapshot(session, participant.role());
  }

  // Tokens are stored only as digests, so a retry cannot be answered with the first token. It
  // gets a fresh one and the first stops working (ADR 0010). The reissue rewrites the whole
  // participant row, so it reads that row only after taking the session lock submit and nudge hold.
  private IssuedSession createOrReissue(String keyHash) {
    Instant now = now();
    LightSessionEntity existing = sessions.findByCreatorKeyHashForUpdate(keyHash).orElse(null);
    if (existing != null) {
      if (existing.expiredAt(now)) {
        throw new LightException(LightError.SESSION_EXPIRED);
      }
      LightParticipantEntity creator =
          participants.findBySessionIdAndRole(existing.getId(), Role.A).orElseThrow();
      String token = secureTokens.newToken();
      creator.replaceToken(tokenHasher.hash(token));
      return new IssuedSession(snapshot(existing, Role.A), token);
    }

    LightSessionEntity session =
        sessions.saveAndFlush(
            new LightSessionEntity(
                UUID.randomUUID(),
                freeInviteCode(),
                content.currentVersion(),
                keyHash,
                now,
                now.plus(properties.sessionTtl())));
    String token = secureTokens.newToken();
    participants.saveAndFlush(
        new LightParticipantEntity(
            UUID.randomUUID(), session.getId(), Role.A, tokenHasher.hash(token), null, now));
    return new IssuedSession(snapshot(session, Role.A), token);
  }

  private String freeInviteCode() {
    for (int i = 0; i < INVITE_CODE_ATTEMPTS; i++) {
      String code = InviteCodes.generate(random);
      if (!sessions.existsByInviteCode(code)) {
        return code;
      }
    }
    throw new IllegalStateException("no free invitation code after " + INVITE_CODE_ATTEMPTS);
  }

  // PostgreSQL keeps microseconds, so the response carries the same instant a later read returns.
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MICROS);
  }

  static SessionSnapshot snapshot(LightSessionEntity session, Role role) {
    return new SessionSnapshot(
        session.getId(),
        session.getInviteCode(),
        role,
        session.getStatus() == LightSessionEntity.Status.READY,
        session.getCreatedAt(),
        session.getExpiresAt());
  }
}
