package com.mirisallim.identity.application;

import com.mirisallim.identity.persistence.AuthSessionRepository;
import com.mirisallim.identity.persistence.LoginChallengeStore;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class IdentityCleanupJob {

  private static final Logger log = LoggerFactory.getLogger(IdentityCleanupJob.class);

  private final AuthSessionRepository sessions;
  private final LoginChallengeStore challenges;
  private final Clock clock;

  IdentityCleanupJob(AuthSessionRepository sessions, LoginChallengeStore challenges, Clock clock) {
    this.sessions = sessions;
    this.challenges = challenges;
    this.clock = clock;
  }

  @Scheduled(cron = "${mirisallim.cleanup.cron}")
  @Transactional
  public void purge() {
    Instant now = clock.instant();
    int purgedSessions = sessions.deleteExpired(now);
    int purgedChallenges = challenges.deleteExpired(now);
    log.info(
        "Purged {} expired auth sessions and {} login challenges",
        purgedSessions,
        purgedChallenges);
  }
}
