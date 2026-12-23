package com.mirisallim.common.ratelimit;

import com.mirisallim.common.security.TokenHasher;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RateLimiter {

  private static final String INCREMENT =
      """
      INSERT INTO rate_limit_counters (bucket_key, window_start, count)
      VALUES (?, ?, 1)
      ON CONFLICT (bucket_key, window_start)
      DO UPDATE SET count = rate_limit_counters.count + 1
      RETURNING count
      """;

  private final JdbcTemplate jdbc;
  private final TokenHasher tokenHasher;
  private final Clock clock;

  public RateLimiter(JdbcTemplate jdbc, TokenHasher tokenHasher, Clock clock) {
    this.jdbc = jdbc;
    this.tokenHasher = tokenHasher;
    this.clock = clock;
  }

  // REQUIRES_NEW commits the attempt even when the caller's transaction rolls back, so a request
  // that fails (an unknown invitation code, say) still counts against the limit.
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void acquire(RateLimitRule rule, String subject) {
    String bucketKey = rule.name() + ":" + tokenHasher.hash(subject);
    Instant now = clock.instant();
    Instant windowStart = windowStart(rule, now);
    Integer count =
        jdbc.queryForObject(
            INCREMENT, Integer.class, bucketKey, windowStart.atOffset(ZoneOffset.UTC));
    if (count == null || count > rule.limit()) {
      throw new RateLimitedException(Duration.between(now, windowStart.plus(rule.window())));
    }
  }

  private static Instant windowStart(RateLimitRule rule, Instant now) {
    long windowMillis = rule.window().toMillis();
    return Instant.ofEpochMilli(Math.floorDiv(now.toEpochMilli(), windowMillis) * windowMillis);
  }
}
