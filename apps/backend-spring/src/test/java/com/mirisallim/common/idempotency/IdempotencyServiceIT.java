package com.mirisallim.common.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.error.DomainException;
import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class IdempotencyServiceIT {

  record Echo(int n) {}

  private static final String OPERATION = "test.echo";

  @Autowired IdempotencyService idempotency;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired TransactionTemplate transactions;
  @Autowired TokenHasher tokenHasher;
  @Autowired IdempotencyRecordStore store;

  private final String subject = "subject-" + UUID.randomUUID();
  private final String key = "key-" + UUID.randomUUID();
  private final AtomicInteger runs = new AtomicInteger();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  private Echo countingAction() {
    return new Echo(runs.incrementAndGet());
  }

  private Echo call(String idempotencyKey, String requestHash, Supplier<Echo> action) {
    return idempotency.execute(subject, OPERATION, idempotencyKey, requestHash, Echo.class, action);
  }

  private static void assertFailsWith(Runnable call, CommonError expected) {
    assertThatThrownBy(call::run)
        .isInstanceOf(IdempotencyException.class)
        .extracting(ex -> ((DomainException) ex).errorCode())
        .isEqualTo(expected);
  }

  @Test
  void noKeyRunsEveryTime() {
    call(null, "", this::countingAction);
    call(null, "", this::countingAction);

    assertThat(runs).hasValue(2);
  }

  @Test
  void sameKeyReplaysStoredResponse() {
    Echo first = call(key, "", this::countingAction);
    Echo second = call(key, "", this::countingAction);

    assertThat(second).isEqualTo(first);
    assertThat(runs).hasValue(1);
  }

  @Test
  void sameKeyDifferentRequestIs422() {
    call(key, "request-a", this::countingAction);

    assertFailsWith(
        () -> call(key, "request-b", this::countingAction), CommonError.IDEMPOTENCY_KEY_REUSED);
    assertThat(runs).hasValue(1);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 256})
  void blankOrOversizedKeyIsMalformed(int length) {
    assertFailsWith(
        () -> call("k".repeat(length), "", this::countingAction), CommonError.MALFORMED_REQUEST);
    assertThat(runs).hasValue(0);
  }

  @Test
  void failedActionReleasesKey() {
    assertThatThrownBy(() ->
            call(
                key,
                "",
                () -> {
                  runs.incrementAndGet();
                  throw new IllegalStateException("action failed");
                }))
        .isInstanceOf(IllegalStateException.class);

    Echo retried = call(key, "", this::countingAction);

    assertThat(retried).isEqualTo(new Echo(2));
  }

  @Test
  void concurrentSameKeyRunsActionOnce() throws Exception {
    CountDownLatch entered = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Supplier<Echo> blockingAction =
        () -> {
          entered.countDown();
          try {
            release.await(10, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
          return countingAction();
        };

    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      CompletionService<Echo> calls = new ExecutorCompletionService<>(pool);
      calls.submit(() -> call(key, "", blockingAction));
      assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
      calls.submit(() -> call(key, "", blockingAction));

      Future<Echo> loser = calls.poll(10, TimeUnit.SECONDS);
      release.countDown();
      Future<Echo> winner = calls.poll(10, TimeUnit.SECONDS);

      assertThat(winner.get()).isEqualTo(new Echo(1));
      assertThatThrownBy(loser::get)
          .isInstanceOf(ExecutionException.class)
          .cause()
          .isInstanceOf(IdempotencyException.class)
          .extracting(ex -> ((DomainException) ex).errorCode())
          .isEqualTo(CommonError.IDEMPOTENCY_IN_PROGRESS);
    }
    assertThat(runs).hasValue(1);
  }

  @Test
  void expiredRecordIsTreatedAsAbsent() {
    call(key, "", this::countingAction);

    clock.advance(Duration.ofHours(24).plusSeconds(1));
    Echo afterExpiry = call(key, "", this::countingAction);

    assertThat(afterExpiry).isEqualTo(new Echo(2));
  }

  @Test
  void abandonedClaimIsRetriableAfterItsLease() {
    store.claim(
        subject,
        OPERATION,
        tokenHasher.hash(key),
        "",
        clock.instant(),
        clock.instant().plus(Duration.ofMinutes(1)));
    assertFailsWith(() -> call(key, "", this::countingAction), CommonError.IDEMPOTENCY_IN_PROGRESS);

    clock.advance(Duration.ofMinutes(1));

    assertThat(call(key, "", this::countingAction)).isEqualTo(new Echo(1));
  }

  @Test
  void keyIsStoredOnlyAsDigest() {
    call(key, "", this::countingAction);

    List<String> stored =
        jdbc.sql("select key_hash from idempotency_records where subject = :subject")
            .param("subject", subject)
            .query(String.class)
            .list();

    assertThat(stored).hasSize(1).allSatisfy(hash -> assertThat(hash).doesNotContain(key));
  }

  @Test
  void refusesToRunInsideCallerTransaction() {
    assertThatThrownBy(
            () -> transactions.executeWithoutResult(status -> call(key, "", this::countingAction)))
        .isInstanceOf(IllegalStateException.class);
    assertThat(runs).hasValue(0);
  }
}
