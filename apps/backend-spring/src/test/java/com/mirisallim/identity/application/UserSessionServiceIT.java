package com.mirisallim.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class UserSessionServiceIT {

  @Autowired UserSessionService sessions;
  @Autowired TokenHasher tokenHasher;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;

  private final String kakaoId = UUID.randomUUID().toString();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void loginIssuesTokenStoredOnlyAsDigest() {
    IssuedLogin login = sessions.login(profile("하나"));

    assertThat(login.token()).hasSize(43);
    assertThat(login.expiresAt()).isEqualTo(MutableClockConfig.START.plus(Duration.ofDays(7)));
    assertThat(tokenHashes()).containsExactly(tokenHasher.hash(login.token()));
  }

  @Test
  void secondLoginKeepsUserAndUpdatesProfile() {
    AuthenticatedUser first =
        sessions.authenticate(sessions.login(profile("하나")).token()).orElseThrow();
    AuthenticatedUser second =
        sessions
            .authenticate(
                sessions.login(new KakaoProfile(kakaoId, "두리", "https://img.example/2")).token())
            .orElseThrow();

    assertThat(second.userId()).isEqualTo(first.userId());
    assertThat(second.displayName()).isEqualTo("두리");
    assertThat(second.profileImageUrl()).isEqualTo("https://img.example/2");
    assertThat(tokenHashes()).hasSize(2);
  }

  @Test
  void concurrentFirstLoginsCreateOneUser() throws Exception {
    int logins = 10;
    ExecutorService pool = Executors.newFixedThreadPool(logins);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<IssuedLogin>> results = new ArrayList<>();
      for (int i = 0; i < logins; i++) {
        results.add(
            pool.submit(() -> {
              start.await();
              return sessions.login(profile("하나"));
            }));
      }
      start.countDown();
      for (Future<IssuedLogin> result : results) {
        assertThat(sessions.authenticate(result.get().token())).isPresent();
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(
            jdbc.sql("SELECT count(*) FROM users WHERE provider_user_id = :id")
                .param("id", kakaoId)
                .query(Integer.class)
                .single())
        .isOne();
    assertThat(tokenHashes()).hasSize(logins);
  }

  @Test
  void sessionEndsExactlyAtExpiry() {
    String token = sessions.login(profile("하나")).token();

    clock.advance(Duration.ofDays(7).minusSeconds(1));
    assertThat(sessions.authenticate(token)).isPresent();

    clock.advance(Duration.ofSeconds(1));
    assertThat(sessions.authenticate(token)).isEmpty();
  }

  @Test
  void logoutRevokesOnlyThatSession() {
    String phone = sessions.login(profile("하나")).token();
    String laptop = sessions.login(profile("하나")).token();

    sessions.logout(phone);

    assertThat(sessions.authenticate(phone)).isEmpty();
    assertThat(sessions.authenticate(laptop)).isPresent();
    assertThatCode(() -> sessions.logout(phone)).doesNotThrowAnyException();
  }

  private KakaoProfile profile(String displayName) {
    return new KakaoProfile(kakaoId, displayName, null);
  }

  private List<String> tokenHashes() {
    return jdbc.sql(
            """
            SELECT s.token_hash FROM auth_sessions s
            JOIN users u ON u.id = s.user_id
            WHERE u.provider_user_id = :id
            """)
        .param("id", kakaoId)
        .query(String.class)
        .list();
  }
}
