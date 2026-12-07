package com.mirisallim.light.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.light.domain.LightInput;
import com.mirisallim.light.domain.LightResultCalculator;
import com.mirisallim.light.domain.Role;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
class LightSubmitConcurrencyIT {

  private static final String ORIGIN = "http://localhost:5173";
  private static final int SESSIONS = 10;

  // Every guess names the partner's answer, so a result computed from the saved answers has all
  // five mutual hits.
  private static final LightInput A_INPUT =
      new LightInput(List.of(0, 1, 2, 3, 0), List.of(3, 2, 1, 0, 3));
  private static final LightInput B_INPUT =
      new LightInput(List.of(3, 2, 1, 0, 3), List.of(0, 1, 2, 3, 0));

  @Autowired MockMvc mvc;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper jsonMapper;
  @Autowired LightInputService inputs;
  @MockitoSpyBean LightResultCalculator calculator;

  private final String ip = randomIp();

  record Pair(UUID sessionId, AuthenticatedParticipant a, AuthenticatedParticipant b) {}

  @Test
  void simultaneousSubmitsComputeEachResultOnce() throws Exception {
    List<Pair> pairs = new ArrayList<>();
    for (int i = 0; i < SESSIONS; i++) {
      Pair pair = startedSession();
      inputs.save(pair.a(), pair.sessionId(), A_INPUT);
      inputs.save(pair.b(), pair.sessionId(), B_INPUT);
      pairs.add(pair);
    }

    ExecutorService pool = Executors.newFixedThreadPool(SESSIONS * 2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Instant>> submits = new ArrayList<>();
      for (Pair pair : pairs) {
        for (AuthenticatedParticipant participant : List.of(pair.a(), pair.b())) {
          submits.add(
              pool.submit(() -> {
                start.await();
                return inputs.submit(participant, pair.sessionId());
              }));
        }
      }
      start.countDown();
      for (Future<Instant> submit : submits) {
        assertThat(submit.get()).isNotNull();
      }
    } finally {
      pool.shutdownNow();
    }

    verify(calculator, times(SESSIONS)).calculate(any(), any(), any());
    for (Pair pair : pairs) {
      Map<String, Object> session =
          jdbc.sql(
                  "select status, ready_at, cached_result ->> 'mutualHitCount' as hits"
                      + " from light_sessions where id = :id")
              .param("id", pair.sessionId())
              .query()
              .singleRow();
      assertThat(session.get("status")).isEqualTo("READY");
      assertThat(session.get("ready_at")).isNotNull();
      assertThat(session.get("hits")).isEqualTo("5");
      assertThat(
              jdbc.sql(
                      "select count(*) from light_participants"
                          + " where session_id = :id and completed_at is not null")
                  .param("id", pair.sessionId())
                  .query(Integer.class)
                  .single())
          .isEqualTo(2);
    }
  }

  private Pair startedSession() throws Exception {
    MvcResult created =
        mvc.perform(
                withIp(post("/api/v1/light/sessions"))
                    .header("Origin", ORIGIN)
                    .header("Idempotency-Key", UUID.randomUUID().toString()))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode body = jsonMapper.readTree(created.getResponse().getContentAsString());
    UUID sessionId = UUID.fromString(body.get("id").asString());
    mvc.perform(
            withIp(
                    post(
                        "/api/v1/light/invitations/{code}/join",
                        body.get("invitationCode").asString()))
                .header("Origin", ORIGIN))
        .andExpect(status().isOk());
    return new Pair(sessionId, participant(sessionId, Role.A), participant(sessionId, Role.B));
  }

  private AuthenticatedParticipant participant(UUID sessionId, Role role) {
    UUID id =
        jdbc.sql("select id from light_participants where session_id = :id and role = :role")
            .param("id", sessionId)
            .param("role", role.name())
            .query(UUID.class)
            .single();
    return new AuthenticatedParticipant(id, sessionId, role);
  }

  private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder request) {
    return request.with(servletRequest -> {
      servletRequest.setRemoteAddr(ip);
      return servletRequest;
    });
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
