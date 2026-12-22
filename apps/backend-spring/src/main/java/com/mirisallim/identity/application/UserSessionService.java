package com.mirisallim.identity.application;

import com.mirisallim.common.security.SecureTokens;
import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.identity.persistence.AuthSessionEntity;
import com.mirisallim.identity.persistence.AuthSessionRepository;
import com.mirisallim.identity.persistence.UserStore;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserSessionService {

  private final UserStore users;
  private final AuthSessionRepository sessions;
  private final SecureTokens tokens;
  private final TokenHasher tokenHasher;
  private final IdentityProperties properties;
  private final Clock clock;

  public UserSessionService(
      UserStore users,
      AuthSessionRepository sessions,
      SecureTokens tokens,
      TokenHasher tokenHasher,
      IdentityProperties properties,
      Clock clock) {
    this.users = users;
    this.sessions = sessions;
    this.tokens = tokens;
    this.tokenHasher = tokenHasher;
    this.properties = properties;
    this.clock = clock;
  }

  @Transactional
  public IssuedLogin login(KakaoProfile profile) {
    Instant now = clock.instant();
    UUID userId =
        users.upsertKakao(
            UUID.randomUUID(),
            profile.providerUserId(),
            profile.displayName(),
            profile.profileImageUrl(),
            now);
    String token = tokens.newToken();
    Instant expiresAt = now.plus(properties.sessionTtl());
    sessions.save(new AuthSessionEntity(tokenHasher.hash(token), userId, now, expiresAt));
    return new IssuedLogin(token, expiresAt);
  }

  public Optional<AuthenticatedUser> authenticate(String rawToken) {
    return sessions
        .findLiveUser(tokenHasher.hash(rawToken), clock.instant())
        .map(user ->
            new AuthenticatedUser(user.getId(), user.getDisplayName(), user.getProfileImageUrl()));
  }

  @Transactional
  public void logout(String rawToken) {
    sessions.deleteByTokenHash(tokenHasher.hash(rawToken));
  }
}
