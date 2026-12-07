package com.mirisallim.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpResolverTest {

  private static ClientIpResolver resolver(List<String> trustedProxies) {
    return new ClientIpResolver(new SecurityProperties(Set.of(), null, trustedProxies));
  }

  private static MockHttpServletRequest request(String remoteAddr, String forwardedFor) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRemoteAddr(remoteAddr);
    request.addHeader("X-Forwarded-For", forwardedFor);
    return request;
  }

  @Test
  void ignoresForwardedForWithoutTrustedProxy() {
    assertThat(resolver(List.of()).resolve(request("10.0.0.5", "203.0.113.7")))
        .isEqualTo("10.0.0.5");
  }

  @Test
  void ignoresForwardedForFromUntrustedPeer() {
    assertThat(resolver(List.of("10.0.0.0/8")).resolve(request("198.51.100.1", "203.0.113.7")))
        .isEqualTo("198.51.100.1");
  }

  @Test
  void usesForwardedForFromTrustedProxy() {
    assertThat(
            resolver(List.of("10.0.0.0/8")).resolve(request("10.0.0.5", "203.0.113.7, 10.0.0.9")))
        .isEqualTo("203.0.113.7");
  }

  @Test
  void spoofedLeftmostIsIgnored() {
    assertThat(resolver(List.of("10.0.0.0/8")).resolve(request("10.0.0.5", "1.1.1.1, 203.0.113.7")))
        .isEqualTo("203.0.113.7");
  }

  @Test
  void malformedHopStopsAtNearestTrustedHop() {
    assertThat(resolver(List.of("10.0.0.0/8")).resolve(request("10.0.0.5", "not-an-ip, 10.0.0.9")))
        .isEqualTo("10.0.0.9");
  }
}
