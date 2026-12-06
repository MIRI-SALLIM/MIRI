package com.mirisallim.light.web;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.light.web.LightTestClient.Participant;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LightStatusIT {

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JsonMapper jsonMapper;

  private LightTestClient light;

  @BeforeEach
  void setUp() {
    clock.set(MutableClockConfig.START);
    light = new LightTestClient(mvc, jsonMapper);
  }

  @Test
  void statusTracksJoinAndCompletion() throws Exception {
    Participant a = light.create();

    light
        .status(a)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.meCompleted").value(false))
        .andExpect(jsonPath("$.partnerJoined").value(false))
        .andExpect(jsonPath("$.partnerCompleted").value(false))
        .andExpect(jsonPath("$.partnerNudgedAt").doesNotExist())
        .andExpect(jsonPath("$.expiresAt").value("2026-12-08T00:00:00Z"));

    Participant b = light.join(a);
    light.status(a).andExpect(jsonPath("$.partnerJoined").value(true));
    light.status(b).andExpect(jsonPath("$.partnerJoined").value(true));

    light.submit(b).andExpect(status().isOk());
    light
        .status(a)
        .andExpect(jsonPath("$.meCompleted").value(false))
        .andExpect(jsonPath("$.partnerCompleted").value(true));
    light
        .status(b)
        .andExpect(jsonPath("$.meCompleted").value(true))
        .andExpect(jsonPath("$.partnerCompleted").value(false));
  }

  @Test
  void nudgeBeforePartnerJoinsIs409() throws Exception {
    Participant a = light.create();

    light
        .nudge(a, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NUDGE_TARGET_UNAVAILABLE"));
  }

  @Test
  void nudgeShowsOnPartnerStatusAndIsLimitedPer24h() throws Exception {
    Participant a = light.create();
    Participant b = light.join(a);

    light.nudge(a, null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("sent"));
    light.status(b).andExpect(jsonPath("$.partnerNudgedAt").value("2026-12-01T00:00:00Z"));
    light.status(a).andExpect(jsonPath("$.partnerNudgedAt").doesNotExist());

    clock.advance(Duration.ofHours(23));
    light
        .nudge(a, null)
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("NUDGE_RATE_LIMITED"));
    light.nudge(b, null).andExpect(status().isOk());

    clock.advance(Duration.ofHours(1));
    light.nudge(a, null).andExpect(status().isOk());
    light.status(b).andExpect(jsonPath("$.partnerNudgedAt").value("2026-12-02T00:00:00Z"));
  }

  @Test
  void nudgeReplayWithSameKeyReturns200() throws Exception {
    Participant a = light.create();
    Participant b = light.join(a);
    String key = UUID.randomUUID().toString();

    light.nudge(a, key).andExpect(status().isOk());
    clock.advance(Duration.ofMinutes(5));
    light.nudge(a, key).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("sent"));

    light.status(b).andExpect(jsonPath("$.partnerNudgedAt").value("2026-12-01T00:00:00Z"));
    light.nudge(a, UUID.randomUUID().toString()).andExpect(status().isTooManyRequests());
  }

  @Test
  void nudgeReplayStillChecksSessionAndExpiry() throws Exception {
    Participant a = light.create();
    light.join(a);
    Participant other = light.create();
    String key = UUID.randomUUID().toString();
    clock.advance(Duration.ofDays(7).minusHours(1));
    light.nudge(a, key).andExpect(status().isOk());

    light
        .nudge(new Participant(other.sessionId(), a.token(), other.invitationCode()), key)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("LIGHT_SESSION_NOT_FOUND"));

    clock.advance(Duration.ofHours(2));
    light
        .nudge(a, key)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }

  @Test
  void nudgeToCompletedPartnerIs409() throws Exception {
    Participant a = light.create();
    Participant b = light.join(a);
    light.submit(b).andExpect(status().isOk());

    light
        .nudge(a, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("NUDGE_TARGET_UNAVAILABLE"));
  }

  @Test
  void expiredSessionIs410() throws Exception {
    Participant a = light.create();
    light.join(a);
    clock.advance(Duration.ofDays(7).plusSeconds(1));

    light
        .status(a)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    light
        .nudge(a, null)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }
}
