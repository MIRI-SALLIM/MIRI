package com.mirisallim.light.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class LightTestClient {

  static final String ORIGIN = "http://localhost:5173";
  static final String COOKIE = "mrs_participant";

  record Participant(UUID sessionId, String token, String invitationCode) {}

  private final MockMvc mvc;
  private final JsonMapper jsonMapper;

  // Create and invitation limits are per IP and counters outlive a test, so each client gets its
  // own address.
  private final String ip = randomIp();

  LightTestClient(MockMvc mvc, JsonMapper jsonMapper) {
    this.mvc = mvc;
    this.jsonMapper = jsonMapper;
  }

  Participant create() throws Exception {
    MvcResult result =
        mvc.perform(
                withIp(post("/api/v1/light/sessions"))
                    .header("Origin", ORIGIN)
                    .header("Idempotency-Key", UUID.randomUUID().toString()))
            .andExpect(MockMvcResultMatchers.status().isCreated())
            .andReturn();
    return participant(result);
  }

  Participant join(Participant creator) throws Exception {
    MvcResult result =
        mvc.perform(
                withIp(post("/api/v1/light/invitations/{code}/join", creator.invitationCode()))
                    .header("Origin", ORIGIN))
            .andExpect(MockMvcResultMatchers.status().isOk())
            .andReturn();
    return participant(result);
  }

  ResultActions input(Participant p) throws Exception {
    return mvc.perform(
        get("/api/v1/light/sessions/{id}/me/input", p.sessionId())
            .cookie(new Cookie(COOKIE, p.token())));
  }

  ResultActions saveInput(Participant p, String json) throws Exception {
    return mvc.perform(
        patch("/api/v1/light/sessions/{id}/me/input", p.sessionId())
            .header("Origin", ORIGIN)
            .cookie(new Cookie(COOKIE, p.token()))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  ResultActions submit(Participant p) throws Exception {
    return mvc.perform(
        post("/api/v1/light/sessions/{id}/me/submit", p.sessionId())
            .header("Origin", ORIGIN)
            .cookie(new Cookie(COOKIE, p.token())));
  }

  ResultActions status(Participant p) throws Exception {
    return mvc.perform(
        get("/api/v1/light/sessions/{id}/status", p.sessionId())
            .cookie(new Cookie(COOKIE, p.token())));
  }

  ResultActions nudge(Participant p, String idempotencyKey) throws Exception {
    MockHttpServletRequestBuilder request =
        post("/api/v1/light/sessions/{id}/nudge", p.sessionId())
            .header("Origin", ORIGIN)
            .cookie(new Cookie(COOKIE, p.token()));
    if (idempotencyKey != null) {
      request.header("Idempotency-Key", idempotencyKey);
    }
    return mvc.perform(request);
  }

  ResultActions result(Participant p) throws Exception {
    return mvc.perform(
        get("/api/v1/light/sessions/{id}/result", p.sessionId())
            .cookie(new Cookie(COOKIE, p.token())));
  }

  JsonNode body(ResultActions actions) throws Exception {
    return jsonMapper.readTree(actions.andReturn().getResponse().getContentAsString());
  }

  private Participant participant(MvcResult result) throws Exception {
    JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsString());
    return new Participant(
        UUID.fromString(body.get("id").asString()),
        result.getResponse().getCookie(COOKIE).getValue(),
        body.get("invitationCode").asString());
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
