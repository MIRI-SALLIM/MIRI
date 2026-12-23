package com.mirisallim.identity.application;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.identity.persistence.LoginChallengeStore;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class LoginChallengeService {

  private final LoginChallengeStore store;
  private final TokenHasher tokenHasher;
  private final IdentityProperties properties;
  private final Clock clock;

  public LoginChallengeService(
      LoginChallengeStore store,
      TokenHasher tokenHasher,
      IdentityProperties properties,
      Clock clock) {
    this.store = store;
    this.tokenHasher = tokenHasher;
    this.properties = properties;
    this.clock = clock;
  }

  public void save(String state, String browserToken, String codeVerifier, String returnTo) {
    Instant expiresAt = clock.instant().plus(properties.challengeTtl());
    store.insert(
        tokenHasher.hash(state), tokenHasher.hash(browserToken), codeVerifier, returnTo, expiresAt);
  }

  public Optional<LoginChallenge> consume(String state, String browserToken) {
    return store
        .consume(tokenHasher.hash(state), tokenHasher.hash(browserToken), clock.instant())
        .map(row -> new LoginChallenge(row.codeVerifier(), row.returnTo()));
  }
}
