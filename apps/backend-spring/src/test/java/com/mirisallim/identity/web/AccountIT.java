package com.mirisallim.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.identity.application.KakaoProfile;
import com.mirisallim.identity.application.UserSessionService;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class AccountIT {

  private static final String ORIGIN = "http://localhost:5173";
  private static final String ACCOUNT = "mrs_account";
  private static final String PARTICIPANT = "mrs_participant";

  @Autowired MockMvc mvc;
  @Autowired UserSessionService sessions;
  @Autowired MutableClock clock;

  @BeforeEach
  void resetClock() {
    clock.set(MutableClockConfig.START);
  }

  @Test
  void meReturnsLoggedInUser() throws Exception {
    String token = login("하나", "https://img.example/1");

    me(token)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.userId").isNotEmpty())
        .andExpect(jsonPath("$.displayName").value("하나"))
        .andExpect(jsonPath("$.profileImageUrl").value("https://img.example/1"));
  }

  @Test
  void meOmitsMissingProfileFields() throws Exception {
    me(login(null, null))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$.userId").isNotEmpty());
  }

  @Test
  void meWithoutCookieReturns401() throws Exception {
    expectAuthRequired(mvc.perform(get("/api/v1/auth/me")));
  }

  @Test
  void meWithForgedCookieReturns401() throws Exception {
    expectAuthRequired(me("forged-token"));
  }

  @Test
  void meWithExpiredSessionReturns401() throws Exception {
    String token = login("하나", null);
    clock.advance(Duration.ofDays(7));

    expectAuthRequired(me(token));
  }

  @Test
  void responsesAreNotStored() throws Exception {
    me(login("하나", null))
        .andExpect(header().string(HttpHeaders.CACHE_CONTROL, Matchers.containsString("no-store")));
  }

  @Test
  void logoutRevokesSessionAndClearsCookie() throws Exception {
    String token = login("하나", null);

    String cookie =
        logout(token, ORIGIN)
            .andExpect(status().isNoContent())
            .andReturn()
            .getResponse()
            .getHeader(HttpHeaders.SET_COOKIE);

    assertThat(cookie)
        .startsWith(ACCOUNT + "=;")
        .contains("Path=/api/v1;", "Max-Age=0", "Secure", "HttpOnly", "SameSite=Lax");
    expectAuthRequired(me(token));
  }

  @Test
  void logoutWithoutSessionStillReturns204() throws Exception {
    mvc.perform(post("/api/v1/auth/logout").header("Origin", ORIGIN))
        .andExpect(status().isNoContent());
    logout("forged-token", ORIGIN).andExpect(status().isNoContent());
  }

  @Test
  void logoutFromForeignOriginIsRejected() throws Exception {
    String token = login("하나", null);

    logout(token, "https://evil.example")
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"));

    me(token).andExpect(status().isOk());
  }

  @Test
  void providersReportsKakaoDisabled() throws Exception {
    mvc.perform(get("/api/v1/auth/providers"))
        .andExpect(status().isOk())
        .andExpect(content().json("{\"kakao\": false}"));
  }

  @Test
  void kakaoStartIsNotFoundWhenDisabled() throws Exception {
    mvc.perform(get("/api/v1/auth/kakao/start"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
  }

  @Test
  void participantTokenCannotReachUserApi() throws Exception {
    String participant =
        mvc.perform(
                post("/api/v1/light/sessions")
                    .header("Origin", ORIGIN)
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .with(request -> {
                      request.setRemoteAddr("198.51.100.23");
                      return request;
                    }))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getCookie(PARTICIPANT)
            .getValue();

    expectAuthRequired(me(participant));
    expectAuthRequired(
        mvc.perform(get("/api/v1/auth/me").cookie(new Cookie(PARTICIPANT, participant))));
  }

  @Test
  void accountTokenCannotReachLightApi() throws Exception {
    String token = login("하나", null);

    for (String name : new String[] {ACCOUNT, PARTICIPANT}) {
      mvc.perform(get("/api/v1/light/me/session").cookie(new Cookie(name, token)))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("PARTICIPANT_UNAUTHORIZED"));
    }
  }

  @Test
  void deepPathsRequireLogin() throws Exception {
    expectAuthRequired(mvc.perform(get("/api/v1/deep/anything")));

    mvc.perform(get("/api/v1/deep/anything").cookie(new Cookie(ACCOUNT, login("하나", null))))
        .andExpect(status().isNotFound());
  }

  private String login(String displayName, String profileImageUrl) {
    return sessions
        .login(new KakaoProfile(UUID.randomUUID().toString(), displayName, profileImageUrl))
        .token();
  }

  private ResultActions me(String token) throws Exception {
    return mvc.perform(get("/api/v1/auth/me").cookie(new Cookie(ACCOUNT, token)));
  }

  private ResultActions logout(String token, String origin) throws Exception {
    return mvc.perform(
        post("/api/v1/auth/logout").header("Origin", origin).cookie(new Cookie(ACCOUNT, token)));
  }

  private static void expectAuthRequired(ResultActions actions) throws Exception {
    actions
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
  }
}
