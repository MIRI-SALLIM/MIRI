package com.mirisallim.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.common.security.TokenHasher;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@SpringBootTest(
    properties = {
      "mirisallim.identity.public-app-origin=https://app.example",
      "mirisallim.identity.kakao.enabled=true",
      "mirisallim.identity.kakao.client-id=test-key",
      "mirisallim.identity.kakao.client-secret=test-client-secret"
    })
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class KakaoLoginStartIT {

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
  void redirectsToKakao() throws Exception {
    String location = start("/deep").getResponse().getRedirectedUrl();
    MultiValueMap<String, String> query = query(location);

    assertThat(location)
        .startsWith("https://kauth.kakao.com/oauth/authorize?")
        .doesNotContain("test-client-secret");
    assertThat(query.getFirst("client_id")).isEqualTo("test-key");
    assertThat(query.getFirst("response_type")).isEqualTo("code");
    assertThat(query.getFirst("state")).hasSizeGreaterThanOrEqualTo(43);
    assertThat(query.getFirst("code_challenge")).hasSize(43);
    assertThat(query.getFirst("code_challenge_method")).isEqualTo("S256");
    assertThat(query.getFirst("scope")).contains("profile_nickname", "profile_image");
  }

  @Test
  void redirectUriIgnoresRequestHost() throws Exception {
    MvcResult result =
        mvc.perform(
                get("/api/v1/auth/kakao/start")
                    .header(HttpHeaders.HOST, "internal.example")
                    .with(request -> {
                      request.setServerName("internal.example");
                      request.setRemoteAddr(ip);
                      return request;
                    }))
            .andExpect(status().isFound())
            .andReturn();

    assertThat(query(result.getResponse().getRedirectedUrl()).getFirst("redirect_uri"))
        .isEqualTo("https://app.example/api/v1/auth/kakao/callback");
  }

  @Test
  void setsBrowserCookie() throws Exception {
    String cookie = start("/deep").getResponse().getHeader(HttpHeaders.SET_COOKIE);

    assertThat(cookie)
        .startsWith("mrs_oauth_browser=")
        .contains("Path=/api/v1/auth/kakao;", "Max-Age=600", "Secure", "HttpOnly", "SameSite=Lax");
  }

  @Test
  void storesSanitizedReturnTo() throws Exception {
    assertThat(storedReturnTo(start("/deep/join/ABC123"))).isEqualTo("/deep/join/ABC123");
    assertThat(storedReturnTo(start("https://evil.example"))).isEqualTo("/");
  }

  @Test
  void createsNoHttpSession() throws Exception {
    assertThat(start("/deep").getRequest().getSession(false)).isNull();
  }

  @Test
  void providersReportsKakaoEnabled() throws Exception {
    mvc.perform(get("/api/v1/auth/providers")).andExpect(content().json("{\"kakao\": true}"));
  }

  @Test
  void apiRequestsStillGet401InsteadOfLoginRedirect() throws Exception {
    mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
  }

  private MvcResult start(String returnTo) throws Exception {
    return mvc.perform(
            get("/api/v1/auth/kakao/start")
                .param("returnTo", returnTo)
                .with(request -> {
                  request.setRemoteAddr(ip);
                  return request;
                }))
        .andExpect(status().isFound())
        .andReturn();
  }

  private String storedReturnTo(MvcResult result) {
    String state = query(result.getResponse().getRedirectedUrl()).getFirst("state");
    return jdbc.sql("SELECT return_to FROM oauth_challenges WHERE state_hash = :hash")
        .param("hash", tokenHasher.hash(state))
        .query(String.class)
        .single();
  }

  private static MultiValueMap<String, String> query(String location) {
    MultiValueMap<String, String> query =
        UriComponentsBuilder.fromUriString(location).build().getQueryParams();
    query = new org.springframework.util.LinkedMultiValueMap<>(query);
    query.replaceAll((name, values) ->
        values.stream().map(v -> UriUtils.decode(v, StandardCharsets.UTF_8)).toList());
    return query;
  }

  private static String randomIp() {
    ThreadLocalRandom random = ThreadLocalRandom.current();
    return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
  }
}
