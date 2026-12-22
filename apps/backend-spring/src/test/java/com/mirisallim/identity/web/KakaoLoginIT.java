package com.mirisallim.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.common.ratelimit.RateLimiter;
import com.mirisallim.identity.application.LoginChallengeService;
import com.mirisallim.identity.application.UserSessionService;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(
    properties = {
      "mirisallim.identity.public-app-origin=https://app.example",
      "mirisallim.identity.kakao.enabled=true",
      "mirisallim.identity.kakao.client-id=test-key",
      "mirisallim.identity.kakao.client-secret=" + KakaoLoginIT.CLIENT_SECRET
    })
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class KakaoLoginIT {

  static final String CLIENT_SECRET = "stub-client-secret-71bd";
  private static final String APP = "https://app.example";
  private static final String CODE = "stub-authorization-code-c04d";
  // Longer than the configured 5s, which stays as is so that a slow first call cannot time out.
  private static final int SLOWER_THAN_TIMEOUT = 6500;
  private static final KakaoStub KAKAO = new KakaoStub();

  @DynamicPropertySource
  static void kakaoEndpoints(DynamicPropertyRegistry registry) {
    KAKAO.start();
    registry.add(
        "mirisallim.identity.kakao.authorization-uri", () -> KAKAO.url("/oauth/authorize"));
    registry.add("mirisallim.identity.kakao.token-uri", () -> KAKAO.url("/oauth/token"));
    registry.add("mirisallim.identity.kakao.user-info-uri", () -> KAKAO.url("/v2/user/me"));
  }

  record Attempt(String state, String codeChallenge, Cookie browser) {}

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @MockitoSpyBean LoginChallengeService challenges;
  @MockitoSpyBean UserSessionService sessions;
  @MockitoSpyBean RateLimiter rateLimiter;

  private final String ip = randomIp();
  private final long kakaoId = ThreadLocalRandom.current().nextLong(1, 1L << 40);

  @BeforeEach
  void reset() {
    clock.set(MutableClockConfig.START);
    KAKAO.reset();
    KAKAO.issuesTokens();
    KAKAO.userResponds(200, user(kakaoId, "하나", "https://img.example/1"));
  }

  @Test
  void fullLoginFlow() throws Exception {
    MvcResult callback = callback(start("/deep"));

    assertThat(callback.getResponse().getRedirectedUrl()).isEqualTo(APP + "/deep");
    assertThat(callback.getResponse().getCookie("mrs_oauth_browser").getMaxAge()).isZero();
    Cookie account = callback.getResponse().getCookie("mrs_account");
    assertThat(account.getMaxAge()).isEqualTo((int) Duration.ofDays(7).toSeconds());
    assertThat(account.isHttpOnly()).isTrue();
    assertThat(account.getSecure()).isTrue();
    assertThat(account.getPath()).isEqualTo("/api/v1");

    mvc.perform(get("/api/v1/auth/me").cookie(account))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.displayName").value("하나"))
        .andExpect(jsonPath("$.profileImageUrl").value("https://img.example/1"));
    mvc.perform(
            post("/api/v1/auth/logout").header("Origin", "http://localhost:5173").cookie(account))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/auth/me").cookie(account)).andExpect(status().isUnauthorized());
  }

  @Test
  void sendsVerifierMatchingChallenge() throws Exception {
    Attempt attempt = start("/deep");
    callback(attempt);

    assertThat(KAKAO.tokenRequests()).hasSize(1);
    var request = KAKAO.tokenRequests().getFirst();
    Map<String, String> form = form(request.getBodyAsString());
    byte[] digest =
        MessageDigest.getInstance("SHA-256")
            .digest(form.get("code_verifier").getBytes(StandardCharsets.US_ASCII));
    assertThat(Base64.getUrlEncoder().withoutPadding().encodeToString(digest))
        .isEqualTo(attempt.codeChallenge());
    assertThat(form)
        .containsEntry("grant_type", "authorization_code")
        .containsEntry("code", CODE)
        .containsEntry("client_id", "test-key")
        .containsEntry("client_secret", CLIENT_SECRET)
        .containsEntry("redirect_uri", APP + "/api/v1/auth/kakao/callback");
    assertThat(request.containsHeader("Authorization")).isFalse();
    assertThat(KAKAO.userRequests().getFirst().getHeader("Authorization"))
        .isEqualTo("Bearer " + KakaoStub.ACCESS_TOKEN);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"id\": %d}",
        "{\"id\": %d, \"kakao_account\": {}}",
        "{\"id\": %d, \"kakao_account\": {\"profile\": {\"nickname\": \" \"}}}",
        "{\"id\": %d, \"kakao_account\": \"unexpected\"}"
      })
  void loginWithoutProfileConsent(String body) throws Exception {
    KAKAO.userResponds(200, body.formatted(kakaoId));

    MvcResult callback = callback(start("/deep"));

    assertThat(callback.getResponse().getRedirectedUrl()).isEqualTo(APP + "/deep");
    mvc.perform(get("/api/v1/auth/me").cookie(callback.getResponse().getCookie("mrs_account")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1));
  }

  @Test
  void loginWithLargeKakaoId() throws Exception {
    KAKAO.userResponds(200, user(9007199254740993L, "큰수", null));

    callback(start("/deep"));

    assertThat(
            jdbc.sql("SELECT provider_user_id FROM users WHERE display_name = '큰수'")
                .query(String.class)
                .single())
        .isEqualTo("9007199254740993");
  }

  @Test
  void sameCallbackTwiceConcurrentlyLogsInOnce() throws Exception {
    Attempt attempt = start("/deep");
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch go = new CountDownLatch(1);
    List<String> locations = new ArrayList<>();
    try {
      List<Future<String>> callbacks = new ArrayList<>();
      for (int i = 0; i < 2; i++) {
        callbacks.add(
            pool.submit(() -> {
              go.await();
              return callback(attempt).getResponse().getRedirectedUrl();
            }));
      }
      go.countDown();
      for (Future<String> callback : callbacks) {
        locations.add(callback.get());
      }
    } finally {
      pool.shutdownNow();
    }

    assertThat(locations)
        .containsExactlyInAnyOrder(APP + "/deep", APP + "/login?error=LOGIN_RESTART_REQUIRED");
    assertThat(KAKAO.tokenRequests()).hasSize(1);
  }

  @Test
  void callbackFromAnotherBrowserIsRejected() throws Exception {
    Attempt victim = start("/deep");
    Attempt attacker = start("/deep");

    expectFailure(
        () -> callback(new Attempt(victim.state(), "", attacker.browser())),
        "LOGIN_RESTART_REQUIRED",
        0);
    expectFailure(
        () -> callback(new Attempt(victim.state(), "", null)), "LOGIN_RESTART_REQUIRED", 0);
  }

  @Test
  void expiredStateIsRejected() throws Exception {
    Attempt attempt = start("/deep");
    clock.advance(Duration.ofMinutes(10));

    expectFailure(() -> callback(attempt), "LOGIN_RESTART_REQUIRED", 0);
  }

  @Test
  void replayedStateIsRejected() throws Exception {
    Attempt attempt = start("/deep");
    callback(attempt);

    expectFailure(() -> callback(attempt), "LOGIN_RESTART_REQUIRED", 1);
  }

  @Test
  void callbackWithoutParametersIsRejected() throws Exception {
    expectFailure(
        () -> mvc.perform(withIp(get("/api/v1/auth/kakao/callback"))).andReturn(),
        "LOGIN_RESTART_REQUIRED",
        0);
  }

  @Test
  void callbackWithoutStateIsRejected() throws Exception {
    Attempt attempt = start("/deep");

    expectFailure(
        () ->
            mvc.perform(
                    withIp(get("/api/v1/auth/kakao/callback"))
                        .param("code", CODE)
                        .cookie(attempt.browser()))
                .andReturn(),
        "LOGIN_RESTART_REQUIRED",
        0);
  }

  @Test
  void olderTabMustRestartWhileNewerTabSucceeds() throws Exception {
    Attempt older = start("/deep");
    Attempt newer = start("/deep");

    // The browser keeps one cookie per name, so both callbacks carry the newer tab's.
    MvcResult rejected = callback(new Attempt(older.state(), "", newer.browser()));
    assertThat(rejected.getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=LOGIN_RESTART_REQUIRED");
    assertThat(rejected.getResponse().getCookie("mrs_oauth_browser")).isNull();

    assertThat(callback(newer).getResponse().getRedirectedUrl()).isEqualTo(APP + "/deep");
  }

  @Test
  void cancelledConsentReturnsToLogin() throws Exception {
    Attempt attempt = start("/deep");

    MvcResult result = expectFailure(() -> errorCallback(attempt, "access_denied"), null, 0);

    assertThat(result.getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=LOGIN_CANCELLED&returnTo=%2Fdeep");
  }

  @Test
  void homeIsNotRepeatedAsReturnTo() throws Exception {
    Attempt attempt = start("/");

    assertThat(errorCallback(attempt, "access_denied").getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=LOGIN_CANCELLED");
  }

  @ParameterizedTest
  @ValueSource(strings = {"server_error", "temporarily_unavailable"})
  void kakaoOutageReportedOnCallback(String error) throws Exception {
    Attempt attempt = start("/deep");

    expectFailure(() -> errorCallback(attempt, error), "PROVIDER_UNAVAILABLE", 0);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "400 | {\"error\":\"invalid_grant\"} | 0 | LOGIN_RESTART_REQUIRED",
        "400 | not json | 0 | LOGIN_RESTART_REQUIRED",
        "401 | {\"error\":\"invalid_client\"} | 0 | LOGIN_RESTART_REQUIRED",
        "429 | {} | 0 | PROVIDER_UNAVAILABLE",
        "500 | {} | 0 | PROVIDER_UNAVAILABLE",
        "200 | not json | 0 | LOGIN_RESTART_REQUIRED",
        "200 | {} | 0 | LOGIN_RESTART_REQUIRED",
        "200 | {} | " + SLOWER_THAN_TIMEOUT + " | PROVIDER_UNAVAILABLE"
      })
  void tokenEndpointFailures(int status, String body, int delay, String code) throws Exception {
    KAKAO.tokenResponds(status, body, delay);
    Attempt attempt = start("/deep");

    expectFailure(() -> callback(attempt), code, 1);
    assertThat(KAKAO.userRequests()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "401 | {\"code\":-401} | 0 | LOGIN_RESTART_REQUIRED",
        "429 | {} | 0 | PROVIDER_UNAVAILABLE",
        "500 | {} | 0 | PROVIDER_UNAVAILABLE",
        "200 | {\"kakao_account\":{}} | 0 | LOGIN_RESTART_REQUIRED",
        "200 | {\"id\":0} | 0 | LOGIN_RESTART_REQUIRED",
        "200 | {\"id\":\"abc\"} | 0 | LOGIN_RESTART_REQUIRED",
        "200 | not json | 0 | LOGIN_RESTART_REQUIRED",
        "200 | '' | 0 | LOGIN_RESTART_REQUIRED",
        "200 | {} | " + SLOWER_THAN_TIMEOUT + " | PROVIDER_UNAVAILABLE"
      })
  void userInfoFailures(int status, String body, int delay, String code) throws Exception {
    KAKAO.userResponds(status, body, delay);
    Attempt attempt = start("/deep");

    expectFailure(() -> callback(attempt), code, 1);
  }

  @Test
  void databaseOutageSendsBrowserBackToLogin() throws Exception {
    var outage = new DataAccessResourceFailureException("database is down");
    doThrow(outage).when(challenges).save(any(), any(), any(), any());
    MvcResult start = mvc.perform(withIp(get("/api/v1/auth/kakao/start"))).andReturn();
    assertThat(start.getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=PROVIDER_UNAVAILABLE");
    org.mockito.Mockito.reset(challenges);

    doThrow(outage).when(rateLimiter).acquire(any(), any());
    MvcResult limiter = mvc.perform(withIp(get("/api/v1/auth/kakao/start"))).andReturn();
    assertThat(limiter.getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=PROVIDER_UNAVAILABLE");
    org.mockito.Mockito.reset(rateLimiter);

    Attempt beforeConsume = start("/deep");
    doThrow(outage).when(challenges).consume(any(), any());
    expectFailure(() -> callback(beforeConsume), "PROVIDER_UNAVAILABLE", 0);
    org.mockito.Mockito.reset(challenges);

    Attempt beforeLogin = start("/deep");
    doThrow(outage).when(sessions).login(any());
    expectFailure(() -> callback(beforeLogin), "PROVIDER_UNAVAILABLE", 1);
  }

  @Test
  void kakaoTokensAndSecretsNeverReachLogs(CapturedOutput output) throws Exception {
    Attempt succeeded = start("/deep");
    String accountToken = callback(succeeded).getResponse().getCookie("mrs_account").getValue();
    Attempt failed = start("/deep");
    KAKAO.userResponds(500, "{\"leak\":\"stub-response-body\"}");
    callback(failed);

    assertThat(output.getAll()).contains("PROVIDER_UNAVAILABLE");
    assertThat(output.getAll())
        .doesNotContain(
            CODE,
            CLIENT_SECRET,
            KakaoStub.ACCESS_TOKEN,
            KakaoStub.REFRESH_TOKEN,
            "stub-response-body",
            accountToken,
            succeeded.state(),
            failed.state(),
            succeeded.browser().getValue());
  }

  @Test
  void unreadableTokenResponseIsRejected() throws Exception {
    KAKAO.tokenRespondsWithBrokenContentType();
    Attempt attempt = start("/deep");

    expectFailure(() -> callback(attempt), "LOGIN_RESTART_REQUIRED", 1);
  }

  @Test
  void unreadableProfileResponseIsRejected() throws Exception {
    KAKAO.userRespondsWithBrokenContentType();
    Attempt attempt = start("/deep");

    expectFailure(() -> callback(attempt), "LOGIN_RESTART_REQUIRED", 1);
  }

  @Test
  void accessTokenThatCannotBeSentIsRejectedAndNotLogged(CapturedOutput output) throws Exception {
    KAKAO.tokenResponds(200, "{\"token_type\":\"bearer\",\"access_token\":\"split\\nstub-token\"}");
    Attempt attempt = start("/deep");

    expectFailure(() -> callback(attempt), "LOGIN_RESTART_REQUIRED", 1);
    assertThat(output.getAll()).doesNotContain("stub-token");
  }

  @Test
  void loginIgnoresTheCurrentAccountCookie() throws Exception {
    Cookie account = new Cookie("mrs_account", "any-token");
    doThrow(new DataAccessResourceFailureException("database is down"))
        .when(sessions)
        .authenticate(any());

    mvc.perform(withIp(get("/api/v1/auth/kakao/start")).cookie(account))
        .andExpect(status().isFound());
    MvcResult callback =
        mvc.perform(withIp(get("/api/v1/auth/kakao/callback")).cookie(account)).andReturn();
    assertThat(callback.getResponse().getRedirectedUrl())
        .isEqualTo(APP + "/login?error=LOGIN_RESTART_REQUIRED");
  }

  @Test
  void publicEndpointsIgnoreTheCurrentAccountCookie() throws Exception {
    Cookie account = new Cookie("mrs_account", "any-token");
    doThrow(new DataAccessResourceFailureException("session lookup is down"))
        .when(sessions)
        .authenticate(any());

    mvc.perform(get("/api/v1/auth/providers").cookie(account)).andExpect(status().isOk());
    mvc.perform(
            post("/api/v1/auth/logout").header("Origin", "http://localhost:5173").cookie(account))
        .andExpect(status().isNoContent());
  }

  @Test
  void failureLogShowsCauseWithoutItsMessage(CapturedOutput output) throws Exception {
    KAKAO.tokenResponds(401, "{\"error\":\"stub-response-body\"}");
    callback(start("/deep"));
    doThrow(new DataAccessResourceFailureException("stub-database-detail"))
        .when(sessions)
        .login(any());
    KAKAO.issuesTokens();
    callback(start("/deep"));

    assertThat(output.getAll())
        .containsPattern("LOGIN_RESTART_REQUIRED.*Unauthorized\\(401\\)")
        .containsPattern("PROVIDER_UNAVAILABLE.*DataAccessResourceFailureException")
        .doesNotContain("stub-response-body", "stub-database-detail");
  }

  @Test
  void createsNoHttpSession() throws Exception {
    assertThat(callback(start("/deep")).getRequest().getSession(false)).isNull();
  }

  private interface Call {
    MvcResult run() throws Exception;
  }

  // Runs a callback that must fail: no account cookie, no new rows, and the given number of token
  // requests in total since the test began.
  private MvcResult expectFailure(Call call, String code, int tokenRequests) throws Exception {
    int before = rows();
    MvcResult result = call.run();

    if (code != null) {
      assertThat(result.getResponse().getRedirectedUrl()).startsWith(APP + "/login?error=" + code);
    }
    assertThat(result.getResponse().getCookie("mrs_account")).isNull();
    assertThat(rows()).isEqualTo(before);
    assertThat(KAKAO.tokenRequests()).hasSize(tokenRequests);
    return result;
  }

  private int rows() {
    return jdbc.sql("SELECT (SELECT count(*) FROM users) + (SELECT count(*) FROM auth_sessions)")
        .query(Integer.class)
        .single();
  }

  private Attempt start(String returnTo) throws Exception {
    MvcResult result =
        mvc.perform(withIp(get("/api/v1/auth/kakao/start")).param("returnTo", returnTo))
            .andExpect(status().isFound())
            .andReturn();
    String location = result.getResponse().getRedirectedUrl();
    Map<String, String> query = form(location.substring(location.indexOf('?') + 1));
    return new Attempt(
        query.get("state"),
        query.get("code_challenge"),
        result.getResponse().getCookie("mrs_oauth_browser"));
  }

  private MvcResult callback(Attempt attempt) throws Exception {
    return callback(attempt, "code", CODE);
  }

  private MvcResult errorCallback(Attempt attempt, String error) throws Exception {
    return callback(attempt, "error", error);
  }

  private MvcResult callback(Attempt attempt, String name, String value) throws Exception {
    MockHttpServletRequestBuilder request =
        withIp(get("/api/v1/auth/kakao/callback"))
            .param(name, value)
            .param("state", attempt.state());
    if (attempt.browser() != null) {
      request.cookie(attempt.browser());
    }
    return mvc.perform(request).andExpect(status().isFound()).andReturn();
  }

  private MockHttpServletRequestBuilder withIp(MockHttpServletRequestBuilder request) {
    return request.with(servletRequest -> {
      servletRequest.setRemoteAddr(ip);
      return servletRequest;
    });
  }

  private static String user(long id, String nickname, String image) {
    String imageField = image == null ? "" : ",\"thumbnail_image_url\":\"" + image + "\"";
    return """
    {"id":%d,"connected_at":"2026-12-01T00:00:00Z",
     "kakao_account":{"profile":{"nickname":"%s"%s}}}
    """
        .formatted(id, nickname, imageField);
  }

  private static Map<String, String> form(String encoded) {
    return Arrays.stream(encoded.split("&"))
        .map(pair -> pair.split("=", 2))
        .collect(
            Collectors.toMap(
                pair -> pair[0], pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
