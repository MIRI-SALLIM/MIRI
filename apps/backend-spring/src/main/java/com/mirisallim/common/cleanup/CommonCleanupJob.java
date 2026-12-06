package com.mirisallim.common.cleanup;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class CommonCleanupJob {

  private static final Logger log = LoggerFactory.getLogger(CommonCleanupJob.class);

  // Longer than any rate limit window, so a counter is gone only after its window has closed.
  private static final Duration COUNTER_RETENTION = Duration.ofDays(1);

  private final JdbcClient jdbc;
  private final Clock clock;

  CommonCleanupJob(JdbcClient jdbc, Clock clock) {
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Scheduled(cron = "${mirisallim.cleanup.cron}")
  void purge() {
    Instant now = clock.instant();
    int counters =
        jdbc.sql("DELETE FROM rate_limit_counters WHERE window_start < :cutoff")
            .param("cutoff", now.minus(COUNTER_RETENTION).atOffset(ZoneOffset.UTC))
            .update();
    int records =
        jdbc.sql("DELETE FROM idempotency_records WHERE expires_at <= :now")
            .param("now", now.atOffset(ZoneOffset.UTC))
            .update();
    log.info("Purged {} rate limit counters and {} idempotency records", counters, records);
  }
}
