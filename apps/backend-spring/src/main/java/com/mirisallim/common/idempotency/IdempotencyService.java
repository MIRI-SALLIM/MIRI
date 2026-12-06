package com.mirisallim.common.idempotency;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.idempotency.IdempotencyRecordStore.State;
import com.mirisallim.common.idempotency.IdempotencyRecordStore.StoredRecord;
import com.mirisallim.common.security.TokenHasher;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

@Component
public class IdempotencyService {

  private static final int MAX_KEY_LENGTH = 255;
  private static final Duration RETENTION = Duration.ofHours(24);

  // Long enough for any request this API serves. If the process dies mid-action, a retry with the
  // same key gets 409 only until the lease runs out, not for the whole retention period.
  private static final Duration IN_PROGRESS_LEASE = Duration.ofMinutes(1);

  private final IdempotencyRecordStore store;
  private final TokenHasher tokenHasher;
  private final JsonMapper jsonMapper;
  private final Clock clock;

  public IdempotencyService(
      IdempotencyRecordStore store, TokenHasher tokenHasher, JsonMapper jsonMapper, Clock clock) {
    this.store = store;
    this.tokenHasher = tokenHasher;
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  public <T> T execute(
      String subject,
      String operation,
      String key,
      String requestHash,
      Class<T> responseType,
      Supplier<T> action) {
    if (key == null) {
      return action.get();
    }
    if (key.isBlank() || key.length() > MAX_KEY_LENGTH) {
      throw new IdempotencyException(CommonError.MALFORMED_REQUEST);
    }
    // The stored response must describe work that has committed. Inside a caller's transaction
    // the action could still roll back after the response is recorded.
    if (TransactionSynchronizationManager.isActualTransactionActive()) {
      throw new IllegalStateException("IdempotencyService must run outside a transaction");
    }
    String keyHash = tokenHasher.hash(key);
    Instant now = clock.instant();

    if (store.claim(subject, operation, keyHash, requestHash, now, now.plus(IN_PROGRESS_LEASE))) {
      T response;
      try {
        response = action.get();
      } catch (RuntimeException | Error e) {
        store.release(subject, operation, keyHash);
        throw e;
      }
      store.complete(
          subject,
          operation,
          keyHash,
          jsonMapper.writeValueAsString(response),
          clock.instant().plus(RETENTION));
      return response;
    }

    StoredRecord existing =
        store
            .find(subject, operation, keyHash)
            .orElseThrow(() -> new IdempotencyException(CommonError.IDEMPOTENCY_IN_PROGRESS));
    if (!existing.requestHash().equals(requestHash)) {
      throw new IdempotencyException(CommonError.IDEMPOTENCY_KEY_REUSED);
    }
    if (existing.state() == State.IN_PROGRESS) {
      throw new IdempotencyException(CommonError.IDEMPOTENCY_IN_PROGRESS);
    }
    return jsonMapper.readValue(existing.responseBody(), responseType);
  }
}
