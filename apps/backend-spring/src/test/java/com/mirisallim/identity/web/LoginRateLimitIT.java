package com.mirisallim.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

@SpringBootTest(
    properties = {
      "mirisallim.identity.public-app-origin=https://app.example",
      "mirisallim.identity.kakao.enabled=true",
      "mirisallim.identity.kakao.client-id=test-key",
      "mirisallim.identity.kakao.client-secret=test-client-secret"
    })
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LoginRateLimitIT {

  private static final String LIMITED = "https://app.example/login?error=RATE_LIMITED";
  private static final String KAKAO = "https://kauth.kakao.com/oauth/authorize";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JdbcClient jdbc;
  @Autowired TokenHasher tokenHasher;

  private final String ip = randomIp();

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void twentyFirstStartIsRedirectedToLogin() throws Exception {
    startTwentyTimes();
    int challenges = challengeRows();

    MockHttpServletResponse blocked = start(ip);

    assertThat(blocked.getRedirectedUrl()).isEqualTo(LIMITED);
    assertThat(blocked.getCookies()).isEmpty();
    assertThat(challengeRows()).isEqualTo(challenges);
  }

  @Test
  void otherIpIsUnaffected() throws Exception {
    startTwentyTimes();

    assertThat(start(ip).getRedirectedUrl()).isEqualTo(LIMITED);
    assertThat(start(randomIp()).getRedirectedUrl()).startsWith(KAKAO);
  }

  @Test
  void fortyFirstCallbackDoesNotConsumeChallenge() throws Exception {
    MockHttpServletResponse started = start(ip);
    Cookie browser = started.getCookie("mrs_oauth_browser");
    String state =
        UriComponentsBuilder.fromUriString(started.getRedirectedUrl())
            .build()
            .getQueryParams()
            .getFirst("state")
            .replace("%3D", "=");
    for (int i = 0; i < 40; i++) {
      assertThat(cancel(ip, "unknown-state", browser).getRedirectedUrl())
          .endsWith("error=LOGIN_RESTART_REQUIRED");
    }

    assertThat(cancel(ip, state, browser).getRedirectedUrl()).isEqualTo(LIMITED);
    // LOGIN_CANCELLED is only reported for a state that was still there to consume.
    assertThat(cancel(randomIp(), state, browser).getRedirectedUrl())
        .endsWith("error=LOGIN_CANCELLED");
  }

  @Test
  void limitResetsInNextWindow() throws Exception {
    startTwentyTimes();
    assertThat(start(ip).getRedirectedUrl()).isEqualTo(LIMITED);

    clock.advance(Duration.ofMinutes(10));

    assertThat(start(ip).getRedirectedUrl()).startsWith(KAKAO);
  }

  @Test
  void accountEndpointsAreNotCounted() throws Exception {
    for (int i = 0; i < 41; i++) {
      mvc.perform(from(ip, get("/api/v1/auth/providers"))).andExpect(status().isOk());
      mvc.perform(from(ip, get("/api/v1/auth/me"))).andExpect(status().isUnauthorized());
    }

    assertThat(start(ip).getRedirectedUrl()).startsWith(KAKAO);
    assertThat(countersFor(ip)).isOne();
  }

  private void startTwentyTimes() throws Exception {
    for (int i = 0; i < 20; i++) {
      assertThat(start(ip).getRedirectedUrl()).startsWith(KAKAO);
    }
  }

  private MockHttpServletResponse start(String address) throws Exception {
    return mvc.perform(from(address, get("/api/v1/auth/kakao/start")))
        .andExpect(status().isFound())
        .andReturn()
        .getResponse();
  }

  private MockHttpServletResponse cancel(String address, String state, Cookie browser)
      throws Exception {
    return mvc.perform(
            from(address, get("/api/v1/auth/kakao/callback"))
                .param("error", "access_denied")
                .param("state", state)
                .cookie(browser))
        .andExpect(status().isFound())
        .andReturn()
        .getResponse();
  }

  private int challengeRows() {
    return jdbc.sql("SELECT count(*) FROM oauth_challenges").query(Integer.class).single();
  }

  private int countersFor(String address) {
    return jdbc.sql("SELECT count(*) FROM rate_limit_counters WHERE bucket_key LIKE :key")
        .param("key", "auth.login.%:" + tokenHasher.hash(address))
        .query(Integer.class)
        .single();
  }

  private static MockHttpServletRequestBuilder from(
      String address, MockHttpServletRequestBuilder request) {
    return request.with(servletRequest -> {
      servletRequest.setRemoteAddr(address);
      return servletRequest;
    });
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
