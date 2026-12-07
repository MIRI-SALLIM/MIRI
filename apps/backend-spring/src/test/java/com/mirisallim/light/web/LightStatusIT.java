package com.mirisallim.light.web;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.light.web.LightTestClient.Participant;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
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
  void expiredSessionIs410() throws Exception {
    Participant a = light.create();
    light.join(a);
    clock.advance(Duration.ofDays(7).plusSeconds(1));

    light
        .status(a)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }
}
