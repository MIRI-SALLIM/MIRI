package com.mirisallim.light.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LightInputIT {

  private static final String ORIGIN = "http://localhost:5173";
  private static final String COOKIE = "mrs_participant";
  private static final String EMPTY_INPUT =
      "{\"answers\":[null,null,null,null,null],\"guesses\":[null,null,null,null,null]}";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper jsonMapper;

  // The create limit is per IP and counters outlive a test, so each test gets its own address.
  private final String ip = randomIp();

  record Participant(UUID sessionId, String token, String invitationCode) {}

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void newInputIsFiveNulls() throws Exception {
    Participant a = create();

    getInput(a, a.sessionId())
        .andExpect(status().isOk())
        .andExpect(content().json(EMPTY_INPUT, JsonCompareMode.STRICT));
  }

  @Test
  void patchReplacesWholeInputAndIsRepeatable() throws Exception {
    Participant a = create();
    String full = "{\"answers\":[0,1,2,3,0],\"guesses\":[3,2,1,0,3]}";
    String partial = "{\"answers\":[1,null,null,null,2],\"guesses\":[null,null,0,null,null]}";

    patchInput(a, a.sessionId(), full).andExpect(status().isOk());
    MvcResult first = patchInput(a, a.sessionId(), partial).andExpect(status().isOk()).andReturn();
    MvcResult second = patchInput(a, a.sessionId(), partial).andExpect(status().isOk()).andReturn();

    assertThat(body(second)).isEqualTo(body(first)).isEqualTo(jsonMapper.readTree(partial));
    getInput(a, a.sessionId())
        .andExpect(status().isOk())
        .andExpect(content().json(partial, JsonCompareMode.STRICT));
  }

  @Test
  void wrongLengthOrRangeIs422() throws Exception {
    Participant a = create();
    List<String> invalid =
        List.of(
            "{\"answers\":[0,1,2,3],\"guesses\":[0,1,2,3,0]}",
            "{\"answers\":[0,1,2,3,0],\"guesses\":[0,1,4,3,0]}",
            "{\"answers\":[0,-1,2,3,0],\"guesses\":[0,1,2,3,0]}");

    for (String request : invalid) {
      MvcResult result =
          patchInput(a, a.sessionId(), request)
              .andExpect(status().isUnprocessableContent())
              .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
              .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
              .andReturn();
      JsonNode problem = body(result);
      assertThat(problem.propertyNames())
          .isSubsetOf(Set.of("type", "title", "status", "code", "timestamp", "fieldErrors"));
      for (JsonNode violation : problem.path("fieldErrors")) {
        assertThat(violation.propertyNames()).containsExactlyInAnyOrder("field", "reason");
      }
      String text = result.getResponse().getContentAsString();
      JsonNode sent = jsonMapper.readTree(request);
      assertThat(text)
          .doesNotContain(sent.get("answers").toString())
          .doesNotContain(sent.get("guesses").toString());
    }
    getInput(a, a.sessionId()).andExpect(content().json(EMPTY_INPUT, JsonCompareMode.STRICT));
  }

  @Test
  void patchAfterSubmitIs409AndKeepsSubmittedAnswers() throws Exception {
    Participant a = create();
    String submitted = "{\"answers\":[0,1,2,3,0],\"guesses\":[3,2,1,0,3]}";
    patchInput(a, a.sessionId(), submitted).andExpect(status().isOk());
    submit(a, a.sessionId()).andExpect(status().isOk());

    patchInput(a, a.sessionId(), "{\"answers\":[1,1,1,1,1],\"guesses\":[1,1,1,1,1]}")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INPUT_LOCKED"));

    getInput(a, a.sessionId()).andExpect(content().json(submitted, JsonCompareMode.STRICT));
  }

  @Test
  void submitTwiceReturnsSameCompletedAt() throws Exception {
    Participant a = create();

    String key = UUID.randomUUID().toString();

    mvc.perform(submitRequest(a, a.sessionId()).header("Idempotency-Key", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("submitted"))
        .andExpect(jsonPath("$.completedAt").value("2026-12-01T00:00:00Z"));
    clock.advance(Duration.ofHours(1));
    submit(a, a.sessionId())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.completedAt").value("2026-12-01T00:00:00Z"));
    mvc.perform(submitRequest(a, a.sessionId()).header("Idempotency-Key", key))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.completedAt").value("2026-12-01T00:00:00Z"));
  }

  @Test
  void submitReplayStillChecksSessionAndExpiry() throws Exception {
    Participant x = create();
    Participant y = create();
    String key = UUID.randomUUID().toString();
    clock.advance(Duration.ofDays(7).minusHours(1));
    mvc.perform(submitRequest(x, x.sessionId()).header("Idempotency-Key", key))
        .andExpect(status().isOk());

    mvc.perform(submitRequest(x, y.sessionId()).header("Idempotency-Key", key))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("LIGHT_SESSION_NOT_FOUND"));

    clock.advance(Duration.ofHours(2));
    mvc.perform(submitRequest(x, x.sessionId()).header("Idempotency-Key", key))
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }

  @Test
  void cannotReadOrWriteOtherSession() throws Exception {
    Participant x = create();
    Participant y = create();

    for (ResultActions call :
        List.of(
            getInput(x, y.sessionId()),
            patchInput(x, y.sessionId(), "{\"answers\":[0,0,0,0,0],\"guesses\":[0,0,0,0,0]}"),
            submit(x, y.sessionId()))) {
      call.andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("LIGHT_SESSION_NOT_FOUND"));
    }
    assertThat(completed(y.sessionId(), "A")).isFalse();
  }

  @Test
  void expiredSessionRejectsWrites() throws Exception {
    Participant a = create();
    clock.advance(Duration.ofDays(7).plusSeconds(1));

    patchInput(a, a.sessionId(), "{\"answers\":[0,0,0,0,0],\"guesses\":[0,0,0,0,0]}")
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    submit(a, a.sessionId())
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    assertThat(completed(a.sessionId(), "A")).isFalse();
  }

  @Test
  void submitWithoutPartnerStaysCollecting() throws Exception {
    Participant a = create();
    join(a);

    submit(a, a.sessionId()).andExpect(status().isOk());

    assertThat(
            jdbc.sql("select status from light_sessions where id = :id")
                .param("id", a.sessionId())
                .query(String.class)
                .single())
        .isEqualTo("COLLECTING");
    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, a.token())))
        .andExpect(jsonPath("$.status").value("collecting"));
  }

  private Participant create() throws Exception {
    MvcResult result =
        mvc.perform(
                withIp(post("/api/v1/light/sessions"))
                    .header("Origin", ORIGIN)
                    .header("Idempotency-Key", UUID.randomUUID().toString()))
            .andExpect(status().isCreated())
            .andReturn();
    JsonNode body = body(result);
    return new Participant(
        UUID.fromString(body.get("id").asString()),
        result.getResponse().getCookie(COOKIE).getValue(),
        body.get("invitationCode").asString());
  }

  private void join(Participant creator) throws Exception {
    mvc.perform(
            withIp(post("/api/v1/light/invitations/{code}/join", creator.invitationCode()))
                .header("Origin", ORIGIN))
        .andExpect(status().isOk());
  }

  private ResultActions getInput(Participant p, UUID sessionId) throws Exception {
    return mvc.perform(
        get("/api/v1/light/sessions/{id}/me/input", sessionId)
            .cookie(new Cookie(COOKIE, p.token())));
  }

  private ResultActions patchInput(Participant p, UUID sessionId, String json) throws Exception {
    return mvc.perform(
        patch("/api/v1/light/sessions/{id}/me/input", sessionId)
            .header("Origin", ORIGIN)
            .cookie(new Cookie(COOKIE, p.token()))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private ResultActions submit(Participant p, UUID sessionId) throws Exception {
    return mvc.perform(submitRequest(p, sessionId));
  }

  private MockHttpServletRequestBuilder submitRequest(Participant p, UUID sessionId) {
    return post("/api/v1/light/sessions/{id}/me/submit", sessionId)
        .header("Origin", ORIGIN)
        .cookie(new Cookie(COOKIE, p.token()));
  }

  private boolean completed(UUID sessionId, String role) {
    return jdbc.sql(
            "select completed_at is not null from light_participants"
                + " where session_id = :id and role = :role")
        .param("id", sessionId)
        .param("role", role)
        .query(Boolean.class)
        .single();
  }

  private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder request) {
    return request.with(servletRequest -> {
      servletRequest.setRemoteAddr(ip);
      return servletRequest;
    });
  }

  private JsonNode body(MvcResult result) throws Exception {
    return jsonMapper.readTree(result.getResponse().getContentAsString());
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
