package com.mirisallim.common.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

@Component
public class ClientIpResolver {

  private static final String FORWARDED_FOR = "X-Forwarded-For";

  private final List<IpAddressMatcher> trustedProxies;

  public ClientIpResolver(SecurityProperties properties) {
    this.trustedProxies = properties.trustedProxies().stream().map(IpAddressMatcher::new).toList();
  }

  // Each trusted proxy appends the address it received the request from, so only the hops to the
  // right of the first untrusted one were written by our own infrastructure. Anything further
  // left is whatever the client chose to send.
  public String resolve(HttpServletRequest request) {
    String client = request.getRemoteAddr();
    String forwardedFor = request.getHeader(FORWARDED_FOR);
    if (forwardedFor == null || !isTrusted(client)) {
      return client;
    }
    String[] hops = forwardedFor.split(",");
    for (int i = hops.length - 1; i >= 0; i--) {
      String hop = hops[i].strip();
      if (!isIpAddress(hop)) {
        return client;
      }
      client = hop;
      if (!isTrusted(hop)) {
        return hop;
      }
    }
    return client;
  }

  private boolean isTrusted(String address) {
    return trustedProxies.stream().anyMatch(matcher -> matcher.matches(address));
  }

  private static boolean isIpAddress(String value) {
    if (value.indexOf('/') >= 0) {
      return false;
    }
    try {
      new IpAddressMatcher(value);
      return true;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
