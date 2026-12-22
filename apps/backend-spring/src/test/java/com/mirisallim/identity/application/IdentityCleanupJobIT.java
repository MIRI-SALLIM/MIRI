package com.mirisallim.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class IdentityCleanupJobIT {

  @Autowired IdentityCleanupJob cleanup;
  @Autowired UserSessionService sessions;
  @Autowired LoginChallengeService challenges;
  @Autowired TokenHasher tokenHasher;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void purgesOnlyExpiredRows() {
    String kakaoId = UUID.randomUUID().toString();
    KakaoProfile profile = new KakaoProfile(kakaoId, "하나", null);
    String run = UUID.randomUUID().toString();
    String expiredSession = sessions.login(profile).token();
    clock.advance(Duration.ofSeconds(1));
    String liveSession = sessions.login(profile).token();
    // Challenges live 10 minutes, sessions 7 days: start these so both expire on the same second.
    clock.set(MutableClockConfig.START.plus(Duration.ofDays(7)).minus(Duration.ofMinutes(10)));
    challenges.save("expired-" + run, "browser", "verifier", "/");
    clock.advance(Duration.ofSeconds(1));
    challenges.save("live-" + run, "browser", "verifier", "/");

    clock.set(MutableClockConfig.START.plus(Duration.ofDays(7)));
    cleanup.purge();

    assertThat(sessionRows(expiredSession)).isZero();
    assertThat(sessionRows(liveSession)).isOne();
    assertThat(challengeRows("expired-" + run)).isZero();
    assertThat(challengeRows("live-" + run)).isOne();
    assertThat(count("SELECT count(*) FROM users WHERE provider_user_id = :value", kakaoId))
        .isOne();
  }

  private int sessionRows(String token) {
    return count(
        "SELECT count(*) FROM auth_sessions WHERE token_hash = :value", tokenHasher.hash(token));
  }

  private int challengeRows(String state) {
    return count(
        "SELECT count(*) FROM oauth_challenges WHERE state_hash = :value", tokenHasher.hash(state));
  }

  private int count(String sql, String value) {
    return jdbc.sql(sql).param("value", value).query(Integer.class).single();
  }
}
