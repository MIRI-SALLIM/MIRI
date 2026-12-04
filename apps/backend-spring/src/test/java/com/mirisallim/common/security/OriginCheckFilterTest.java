package com.mirisallim.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class OriginCheckFilterTest {

  private final OriginCheckFilter filter =
      new OriginCheckFilter(
          Set.of("https://app.example"),
          new ProblemResponseWriter(
              JsonMapper.builder().build(),
              Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC)));

  private final MockHttpServletResponse response = new MockHttpServletResponse();
  private final MockFilterChain chain = new MockFilterChain();

  private void send(String method, String origin) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/v1/anything");
    if (origin != null) {
      request.addHeader("Origin", origin);
    }
    filter.doFilter(request, response, chain);
  }

  private boolean chainCalled() {
    return chain.getRequest() != null;
  }

  @Test
  void allowsUnsafeMethodFromAllowedOrigin() throws Exception {
    send("POST", "https://app.example");

    assertThat(chainCalled()).isTrue();
  }

  @Test
  void rejectsUnsafeMethodFromUnknownOrigin() throws Exception {
    send("POST", "https://evil.example");

    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(response.getContentAsString()).contains("FORBIDDEN_ORIGIN");
    assertThat(chainCalled()).isFalse();
  }

  @Test
  void rejectsUnsafeMethodWithoutOrigin() throws Exception {
    send("DELETE", null);

    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(chainCalled()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"null", "https://app.example/", "HTTPS://APP.EXAMPLE", "https://app.example:8443"})
  void matchesOriginExactly(String origin) throws Exception {
    send("PUT", origin);

    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(chainCalled()).isFalse();
  }

  @Test
  void doesNotCheckSafeMethods() throws Exception {
    send("GET", "https://evil.example");

    assertThat(chainCalled()).isTrue();
  }
}
