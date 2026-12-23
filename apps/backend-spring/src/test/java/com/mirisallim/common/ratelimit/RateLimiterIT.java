package com.mirisallim.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class RateLimiterIT {

  @Autowired RateLimiter rateLimiter;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired TransactionTemplate transactions;

  private final String subject = "subject-" + UUID.randomUUID();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  private static RateLimitRule rule(int limit) {
    return new RateLimitRule("test-" + UUID.randomUUID(), limit, Duration.ofMinutes(10));
  }

  @Test
  void allowsUpToLimitThenRejects() {
    RateLimitRule rule = rule(3);

    for (int i = 0; i < 3; i++) {
      rateLimiter.acquire(rule, subject);
    }

    assertThatThrownBy(() -> rateLimiter.acquire(rule, subject))
        .isInstanceOf(RateLimitedException.class);
  }

  @Test
  void rejectionTellsTheSecondsLeftInTheWindow() {
    RateLimitRule rule = rule(1);
    rateLimiter.acquire(rule, subject);

    clock.advance(Duration.ofMinutes(7).plusMillis(500));
    assertThat(retryAfterOf(rule)).isEqualTo("180");

    clock.advance(Duration.ofSeconds(179).plusMillis(499));
    assertThat(retryAfterOf(rule)).isEqualTo("1");
  }

  @Test
  void newWindowResets() {
    RateLimitRule rule = rule(1);
    rateLimiter.acquire(rule, subject);
    assertThatThrownBy(() -> rateLimiter.acquire(rule, subject))
        .isInstanceOf(RateLimitedException.class);

    clock.advance(rule.window());

    assertThatCode(() -> rateLimiter.acquire(rule, subject)).doesNotThrowAnyException();
  }

  @Test
  void subjectsAreIndependent() {
    RateLimitRule rule = rule(1);
    rateLimiter.acquire(rule, subject);

    assertThatCode(() -> rateLimiter.acquire(rule, "other-" + subject)).doesNotThrowAnyException();
  }

  @Test
  void countSurvivesCallerRollback() {
    RateLimitRule rule = rule(5);

    assertThatThrownBy(() ->
            transactions.executeWithoutResult(status -> {
              rateLimiter.acquire(rule, subject);
              throw new IllegalStateException("business failure");
            }))
        .isInstanceOf(IllegalStateException.class);

    assertThat(countsFor(rule)).containsExactly(1);
  }

  @Test
  void concurrentAcquireNeverExceedsLimit() throws Exception {
    RateLimitRule rule = rule(5);
    int threads = 20;
    CountDownLatch start = new CountDownLatch(1);
    List<Callable<Boolean>> attempts = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      attempts.add(() -> {
        start.await();
        try {
          rateLimiter.acquire(rule, subject);
          return true;
        } catch (RateLimitedException e) {
          return false;
        }
      });
    }

    List<Future<Boolean>> results;
    try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
      results = attempts.stream().map(pool::submit).toList();
      start.countDown();
    }

    long allowed = 0;
    for (Future<Boolean> result : results) {
      if (result.get()) {
        allowed++;
      }
    }
    assertThat(allowed).isEqualTo(5);
  }

  @Test
  void subjectIsStoredOnlyAsDigest() {
    RateLimitRule rule = rule(5);
    rateLimiter.acquire(rule, subject);

    List<String> keys =
        jdbc.sql("select bucket_key from rate_limit_counters where bucket_key like :prefix")
            .param("prefix", rule.name() + ":%")
            .query(String.class)
            .list();

    assertThat(keys).hasSize(1).allSatisfy(key -> assertThat(key).doesNotContain(subject));
  }

  private String retryAfterOf(RateLimitRule rule) {
    return catchThrowableOfType(
            RateLimitedException.class, () -> rateLimiter.acquire(rule, subject))
        .headers()
        .getFirst(HttpHeaders.RETRY_AFTER);
  }

  private List<Integer> countsFor(RateLimitRule rule) {
    return jdbc.sql("select count from rate_limit_counters where bucket_key like :prefix")
        .param("prefix", rule.name() + ":%")
        .query(Integer.class)
        .list();
  }
}
