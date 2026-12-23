package com.mirisallim.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
class LoginChallengeServiceIT {

  @Autowired LoginChallengeService challenges;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;

  private final String state = "state-" + UUID.randomUUID();
  private final String browser = "browser-" + UUID.randomUUID();
  private final String verifier = "verifier-" + UUID.randomUUID();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void consumesOnce() {
    challenges.save(state, browser, verifier, "/deep");

    assertThat(challenges.consume(state, browser)).contains(new LoginChallenge(verifier, "/deep"));
    assertThat(challenges.consume(state, browser)).isEmpty();
  }

  @Test
  void wrongBrowserDoesNotConsume() {
    challenges.save(state, browser, verifier, "/deep");

    assertThat(challenges.consume(state, "another-browser")).isEmpty();
    assertThat(challenges.consume(state, browser)).isPresent();
  }

  @Test
  void expiredChallengeIsRejected() {
    challenges.save(state, browser, verifier, "/deep");

    clock.advance(Duration.ofMinutes(10));

    assertThat(challenges.consume(state, browser)).isEmpty();
  }

  @Test
  void challengeIsUsableUntilExpiry() {
    challenges.save(state, browser, verifier, "/deep");

    clock.advance(Duration.ofMinutes(10).minusSeconds(1));

    assertThat(challenges.consume(state, browser)).isPresent();
  }

  @Test
  void concurrentConsumersHaveOneWinner() throws Exception {
    challenges.save(state, browser, verifier, "/deep");
    int consumers = 10;
    ExecutorService pool = Executors.newFixedThreadPool(consumers);
    CountDownLatch start = new CountDownLatch(1);
    List<Optional<LoginChallenge>> results = new ArrayList<>();
    try {
      List<Future<Optional<LoginChallenge>>> futures = new ArrayList<>();
      for (int i = 0; i < consumers; i++) {
        futures.add(
            pool.submit(() -> {
              start.await();
              return challenges.consume(state, browser);
            }));
      }
      start.countDown();
      for (Future<Optional<LoginChallenge>> future : futures) {
        results.add(future.get());
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(results.stream().filter(Optional::isPresent)).hasSize(1);
  }

  @Test
  void storesOnlyDigests() {
    challenges.save(state, browser, verifier, "/deep");

    Map<String, Object> row =
        jdbc.sql(
                "SELECT state_hash, browser_hash FROM oauth_challenges"
                    + " WHERE code_verifier = :verifier")
            .param("verifier", verifier)
            .query()
            .singleRow();
    assertThat(row.get("state_hash")).asString().hasSize(64).isNotEqualTo(state);
    assertThat(row.get("browser_hash")).asString().hasSize(64).isNotEqualTo(browser);
  }
}
