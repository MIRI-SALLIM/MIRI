package com.mirisallim.light.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.light.domain.InviteCodes;
import com.mirisallim.support.LockWaits;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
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
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LightInvitationIT {

  private static final String ORIGIN = "http://localhost:5173";
  private static final String COOKIE = "mrs_participant";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired JsonMapper jsonMapper;
  @Autowired TransactionTemplate transactions;

  // Invitation limits are per IP and counters outlive a test, so each test gets its own address.
  private final String ip = randomIp();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void lookupShowsLightInvitation() throws Exception {
    String code = invitationCode(create());

    lookup(code)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mode").value("light"))
        .andExpect(jsonPath("$.duration").value("3분"))
        .andExpect(jsonPath("$.expiresAt").value("2026-12-08T00:00:00Z"));
    lookup("mrs-" + code.toLowerCase()).andExpect(status().isOk());
  }

  @Test
  void unknownExpiredAndTakenLookLikeTheSame404() throws Exception {
    String taken = invitationCode(create());
    join(taken, null, null).andExpect(status().isOk());
    String expired = invitationCode(create());
    clock.advance(Duration.ofDays(7).plusSeconds(1));

    List<MvcResult> misses =
        List.of(
            lookup("ZZZZZZ").andReturn(),
            lookup("A7K2M0").andReturn(),
            lookup(expired).andReturn(),
            lookup(taken).andReturn(),
            join(expired, null, null).andReturn(),
            join(taken, UUID.randomUUID().toString(), null).andReturn());

    JsonNode first = withoutTimestamp(misses.getFirst());
    assertThat(first.get("status").asInt()).isEqualTo(404);
    assertThat(first.get("code").asString()).isEqualTo("INVITATION_UNAVAILABLE");
    for (MvcResult miss : misses) {
      assertThat(miss.getResponse().getContentType())
          .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
      assertThat(withoutTimestamp(miss)).isEqualTo(first);
    }
  }

  @Test
  void joinIssuesRoleBCookie() throws Exception {
    MvcResult created = create();

    MvcResult joined =
        join(invitationCode(created), UUID.randomUUID().toString(), null)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.myRole").value("B"))
            .andExpect(jsonPath("$.status").value("collecting"))
            .andExpect(jsonPath("$.id").value(sessionId(created).toString()))
            .andReturn();
    assertThat(joined.getResponse().getHeader(HttpHeaders.SET_COOKIE))
        .startsWith(COOKIE + "=")
        .contains("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/light");

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, cookieValue(joined))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(sessionId(created).toString()))
        .andExpect(jsonPath("$.myRole").value("B"));
  }

  @Test
  void creatorJoiningOwnInvitationIs409AndKeepsCookie() throws Exception {
    MvcResult created = create();
    String creatorToken = cookieValue(created);

    MvcResult refused =
        join(invitationCode(created), null, creatorToken)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("SELF_INVITATION"))
            .andReturn();
    assertThat(refused.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, creatorToken)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.myRole").value("A"));
    lookup(invitationCode(created)).andExpect(status().isOk());
  }

  @Test
  void partnerJoiningAgainKeepsToken() throws Exception {
    MvcResult created = create();
    String partnerToken = cookieValue(join(invitationCode(created), null, null).andReturn());

    MvcResult again =
        join(invitationCode(created), null, partnerToken)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(sessionId(created).toString()))
            .andExpect(jsonPath("$.myRole").value("B"))
            .andReturn();
    assertThat(again.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();

    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, partnerToken)))
        .andExpect(status().isOk());
  }

  @Test
  void joinReplayWithSameKeyReissuesToken() throws Exception {
    MvcResult created = create();
    String code = invitationCode(created);
    String key = UUID.randomUUID().toString();

    MvcResult first = join(code, key, null).andExpect(status().isOk()).andReturn();
    MvcResult second = join(code, key, null).andExpect(status().isOk()).andReturn();

    assertThat(sessionId(second)).isEqualTo(sessionId(created)).isEqualTo(sessionId(first));
    assertThat(cookieValue(second)).isNotEqualTo(cookieValue(first));
    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, cookieValue(first))))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(COOKIE, cookieValue(second))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.myRole").value("B"));

    join(code, UUID.randomUUID().toString(), null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("INVITATION_UNAVAILABLE"));
  }

  @Test
  void concurrentJoinHasOneWinner() throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      for (int round = 0; round < 10; round++) {
        MvcResult created = create();
        UUID sessionId = sessionId(created);
        String code = invitationCode(created);

        List<Future<MvcResult>> joins =
            transactions.execute(status -> {
              // Holding the session row lets both joins find the slot empty and then park on
              // their insert, so the unique constraint, not timing, picks the winner.
              jdbc.sql("select id from light_sessions where id = :id for update")
                  .param("id", sessionId)
                  .query(UUID.class)
                  .single();
              List<Future<MvcResult>> started = new ArrayList<>();
              for (int i = 0; i < 2; i++) {
                started.add(
                    pool.submit(() -> join(code, UUID.randomUUID().toString(), null).andReturn()));
              }
              LockWaits.await(jdbc, 2, "insert into light_participants%");
              return started;
            });

        List<Integer> statuses = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (Future<MvcResult> join : joins) {
          MvcResult result = join.get();
          statuses.add(result.getResponse().getStatus());
          if (result.getResponse().getStatus() == 409) {
            codes.add(body(result).get("code").asString());
          }
        }
        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(codes).containsExactly("LIGHT_SLOT_TAKEN");
        assertThat(
                jdbc.sql(
                        "select count(*) from light_participants where session_id = :id and role = 'B'")
                    .param("id", sessionId)
                    .query(Integer.class)
                    .single())
            .isEqualTo(1);
      }
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void joinRetryKeepsWhatASessionWriterCommittedMeanwhile() throws Exception {
    MvcResult created = create();
    UUID sessionId = sessionId(created);
    String code = invitationCode(created);
    String key = UUID.randomUUID().toString();
    join(code, key, null).andExpect(status().isOk());

    ExecutorService pool = Executors.newSingleThreadExecutor();
    try {
      Future<MvcResult> retry =
          transactions.execute(status -> {
            // Plays a submit by B: it holds the session row and completes B before committing.
            jdbc.sql("select id from light_sessions where id = :id for update")
                .param("id", sessionId)
                .query(UUID.class)
                .single();
            jdbc.sql(
                    "update light_participants set completed_at = now()"
                        + " where session_id = :id and role = 'B'")
                .param("id", sessionId)
                .update();
            Future<MvcResult> started = pool.submit(() -> join(code, key, null).andReturn());
            LockWaits.await(jdbc, 1, "%light_%");
            return started;
          });

      assertThat(retry.get().getResponse().getStatus()).isEqualTo(200);
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            jdbc.sql(
                    "select completed_at is not null from light_participants"
                        + " where session_id = :id and role = 'B'")
                .param("id", sessionId)
                .query(Boolean.class)
                .single())
        .isTrue();
  }

  @Test
  void failedAttemptsAreRateLimitedPerCode() throws Exception {
    for (String variant : List.of("ZZZZZZ", "zzzzzz", "MRS-ZZZZZZ")) {
      for (int i = 0; i < 3; i++) {
        lookup(variant).andExpect(status().isNotFound());
      }
    }
    join("ZZZZZZ", null, null).andExpect(status().isNotFound());

    lookup("ZZZZZZ")
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "600"))
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    lookup("YYYYYY").andExpect(status().isNotFound());
  }

  @Test
  void enumerationIsRateLimitedPerIp() throws Exception {
    Set<String> codes = new HashSet<>();
    while (codes.size() < 31) {
      codes.add(InviteCodes.generate(ThreadLocalRandom.current()));
    }
    List<String> attempts = List.copyOf(codes);

    for (String code : attempts.subList(0, 30)) {
      lookup(code).andExpect(status().isNotFound());
    }
    lookup(attempts.get(30))
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
  }

  @Test
  void responsesNeverEchoTheCode() throws Exception {
    String code = "QWERTY";
    List<MvcResult> results = new ArrayList<>();
    for (int i = 0; i < 11; i++) {
      results.add(lookup(code).andReturn());
    }
    results.add(join(code, null, null).andReturn());

    assertThat(results.getFirst().getResponse().getStatus()).isEqualTo(404);
    assertThat(results.getLast().getResponse().getStatus()).isEqualTo(429);
    for (MvcResult result : results) {
      assertThat(result.getResponse().getContentAsString()).doesNotContainIgnoringCase(code);
    }
  }

  private MvcResult create() throws Exception {
    return mvc.perform(
            withIp(post("/api/v1/light/sessions"))
                .header("Origin", ORIGIN)
                .header("Idempotency-Key", UUID.randomUUID().toString()))
        .andExpect(status().isCreated())
        .andReturn();
  }

  private ResultActions lookup(String code) throws Exception {
    return mvc.perform(withIp(get("/api/v1/light/invitations/{code}", code)));
  }

  private ResultActions join(String code, String idempotencyKey, String token) throws Exception {
    MockHttpServletRequestBuilder request =
        withIp(post("/api/v1/light/invitations/{code}/join", code)).header("Origin", ORIGIN);
    if (idempotencyKey != null) {
      request.header("Idempotency-Key", idempotencyKey);
    }
    if (token != null) {
      request.cookie(new Cookie(COOKIE, token));
    }
    return mvc.perform(request);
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

  private JsonNode withoutTimestamp(MvcResult result) throws Exception {
    ObjectNode node = (ObjectNode) body(result);
    node.remove("timestamp");
    return node;
  }

  private String invitationCode(MvcResult result) throws Exception {
    return body(result).get("invitationCode").asString();
  }

  private UUID sessionId(MvcResult result) throws Exception {
    return UUID.fromString(body(result).get("id").asString());
  }

  private static String cookieValue(MvcResult result) {
    Cookie cookie = result.getResponse().getCookie(COOKIE);
    assertThat(cookie).isNotNull();
    return cookie.getValue();
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
