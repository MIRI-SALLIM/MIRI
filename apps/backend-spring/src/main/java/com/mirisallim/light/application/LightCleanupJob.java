package com.mirisallim.light.application;

import com.mirisallim.light.persistence.LightSessionRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class LightCleanupJob {

  private static final Logger log = LoggerFactory.getLogger(LightCleanupJob.class);

  private final LightSessionRepository sessions;
  private final Clock clock;

  LightCleanupJob(LightSessionRepository sessions, Clock clock) {
    this.sessions = sessions;
    this.clock = clock;
  }

  @Scheduled(cron = "${mirisallim.cleanup.cron}")
  @Transactional
  public void purge() {
    int purged = sessions.deleteExpired(clock.instant());
    log.info("Purged {} expired Light sessions", purged);
  }
}
