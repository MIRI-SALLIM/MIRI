package com.mirisallim.light.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.common.error.DomainException;
import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightAccess;
import com.mirisallim.light.application.LightError;
import com.mirisallim.light.domain.Role;
import com.mirisallim.support.LockWaits;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LightSessionIT {

  private static final String ORIGIN = "http://localhost:5173";
  private static final String COOKIE = "mrs_participant";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper jsonMapper;
  @Autowired LightAccess access;
  @Autowired TransactionTemplate transactions;

  // The create limit is per IP and counters outlive a test, so each test gets its own address.
  private final String ip = randomIp();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void questionsArePublic() throws Exception {
    mvc.perform(get("/api/v1/light/questions"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value("light-v1"))
        .andExpect(jsonPath("$.questions.length()").value(5))
        .andExpect(jsonPath("$.questions[0].id").value("monthly_income"))
        .andExpect(jsonPath("$.questions[0].options.length()").value(4));

    mvc.perform(get("/api/v1/light/questions").param("version", "nope"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("QUESTION_SET_NOT_FOUND"));
  }

  @Test
  void createIssuesCookieAndSession() throws Exception {
    MvcResult result =
        create(UUID.randomUUID().toString())
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.myRole").value("A"))
            .andExpect(jsonPath("$.status").value("collecting"))
            .andExpect(jsonPath("$.invitationCode", Matchers.hasLength(6)))
            .andExpect(jsonPath("$.expiresAt").value("2026-12-08T00:00:00Z"))
            .andReturn();

    String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
    assertThat(setCookie)
        .startsWith(COOKIE + "=")
        .contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/light", "Max-Age=604800");

    String token = cookieValue(result);
    UUID sessionId = sessionId(result);
    String tokenHash =
        jdbc.sql("select token_hash from light_participants where session_id = :id")
            .param("id", sessionId)
            .query(String.class)
            .single();
    assertThat(tokenHash).isNotEqualTo(token).doesNotContain(token);

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, token)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(sessionId.toString()))
        .andExpect(jsonPath("$.myRole").value("A"));
  }

  @Test
  void createRequiresIdempotencyKey() throws Exception {
    mvc.perform(withIp(post("/api/v1/light/sessions").header("Origin", ORIGIN)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
  }

  @Test
  void createReplayReturnsSameSessionWithNewToken() throws Exception {
    String key = UUID.randomUUID().toString();
    MvcResult first = create(key).andExpect(status().isCreated()).andReturn();
    MvcResult second = create(key).andExpect(status().isCreated()).andReturn();

    assertThat(sessionId(second)).isEqualTo(sessionId(first));
    assertThat(cookieValue(second)).isNotEqualTo(cookieValue(first));

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, cookieValue(first))))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, cookieValue(second))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(sessionId(first).toString()));
  }

  @Test
  void createRetryKeepsWhatASessionWriterCommittedMeanwhile() throws Exception {
    String key = UUID.randomUUID().toString();
    UUID sessionId = sessionId(create(key).andExpect(status().isCreated()).andReturn());

    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<MvcResult> retry =
          transactions.execute(status -> {
            // Plays a submit by A: it holds the session row and completes A before committing.
            jdbc.sql("select id from light_sessions where id = :id for update")
                .param("id", sessionId)
                .query(UUID.class)
                .single();
            jdbc.sql(
                    "update light_participants set completed_at = now()"
                        + " where session_id = :id and role = 'A'")
                .param("id", sessionId)
                .update();
            Future<MvcResult> started = pool.submit(() -> create(key).andReturn());
            LockWaits.await(jdbc, 1, "%light_%");
            return started;
          });

      assertThat(retry.get().getResponse().getStatus()).isEqualTo(201);
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            jdbc.sql(
                    "select completed_at is not null from light_participants"
                        + " where session_id = :id and role = 'A'")
                .param("id", sessionId)
                .query(Boolean.class)
                .single())
        .isTrue();
  }

  @Test
  void meSessionRequiresCookie() throws Exception {
    mvc.perform(get("/api/v1/light/me/session"))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("PARTICIPANT_UNAUTHORIZED"));

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, "not-a-token")))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("PARTICIPANT_UNAUTHORIZED"));
  }

  @Test
  void expiredSessionIs410() throws Exception {
    String token = cookieValue(create(UUID.randomUUID().toString()).andReturn());

    clock.advance(Duration.ofDays(7).plusSeconds(1));

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, token)))
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }

  @Test
  void anotherSessionsIdIs404AndOwnExpiredSessionIs410() throws Exception {
    AuthenticatedParticipant mine = participantOf(create(UUID.randomUUID().toString()).andReturn());
    UUID other = sessionId(create(UUID.randomUUID().toString()).andReturn());

    assertThatThrownBy(() -> access.requireOwnActive(mine, other, false))
        .isInstanceOfSatisfying(
            DomainException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(LightError.LIGHT_SESSION_NOT_FOUND));

    clock.advance(Duration.ofDays(7));

    assertThatThrownBy(() ->
            transactions.executeWithoutResult(
                status -> access.requireOwnActive(mine, mine.sessionId(), true)))
        .isInstanceOfSatisfying(
            DomainException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(LightError.SESSION_EXPIRED));
    assertThatThrownBy(() -> access.requireOwnActive(mine, other, false))
        .isInstanceOfSatisfying(
            DomainException.class,
            ex -> assertThat(ex.errorCode()).isEqualTo(LightError.LIGHT_SESSION_NOT_FOUND));
  }

  @Test
  void createWithoutOriginIs403() throws Exception {
    mvc.perform(
            withIp(post("/api/v1/light/sessions"))
                .header("Idempotency-Key", UUID.randomUUID().toString()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"));
  }

  @Test
  void createIsRateLimitedPerIp() throws Exception {
    for (int i = 0; i < 20; i++) {
      create(UUID.randomUUID().toString()).andExpect(status().isCreated());
    }

    create(UUID.randomUUID().toString())
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void unknownLightPathWithCookieIs404() throws Exception {
    String token = cookieValue(create(UUID.randomUUID().toString()).andReturn());

    mvc.perform(get("/api/v1/light/nope").cookie(new Cookie(COOKIE, token)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mvc.perform(get("/api/v1/light/nope"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("PARTICIPANT_UNAUTHORIZED"));
  }

  @Test
  void responsesCarryNoStore() throws Exception {
    create(UUID.randomUUID().toString())
        .andExpect(status().isCreated())
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")))
        .andExpect(
            header()
                .string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"));
    mvc.perform(get("/api/v1/light/questions"))
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")));
    mvc.perform(get("/api/v1/light/me/session"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")));
  }

  private ResultActions create(String idempotencyKey) throws Exception {
    return mvc.perform(
        withIp(post("/api/v1/light/sessions"))
            .header("Origin", ORIGIN)
            .header("Idempotency-Key", idempotencyKey));
  }

  private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder request) {
    return request.with(servletRequest -> {
      servletRequest.setRemoteAddr(ip);
      return servletRequest;
    });
  }

  private static String cookieValue(MvcResult result) {
    Cookie cookie = result.getResponse().getCookie(COOKIE);
    assertThat(cookie).isNotNull();
    return cookie.getValue();
  }

  private UUID sessionId(MvcResult result) throws Exception {
    JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsString());
    return UUID.fromString(body.get("id").asString());
  }

  private AuthenticatedParticipant participantOf(MvcResult result) throws Exception {
    UUID sessionId = sessionId(result);
    UUID participantId =
        jdbc.sql("select id from light_participants where session_id = :id and role = 'A'")
            .param("id", sessionId)
            .query(UUID.class)
            .single();
    return new AuthenticatedParticipant(participantId, sessionId, Role.A);
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
