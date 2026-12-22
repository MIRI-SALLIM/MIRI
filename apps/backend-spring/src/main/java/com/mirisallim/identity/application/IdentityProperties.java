package com.mirisallim.identity.application;

import com.mirisallim.common.ratelimit.RateLimitRule;
import java.net.URI;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mirisallim.identity")
public record IdentityProperties(
    String publicAppOrigin,
    Duration sessionTtl,
    Duration challengeTtl,
    boolean cookieSecure,
    RateLimitRule loginStart,
    RateLimitRule loginCallback,
    Kakao kakao) {

  // The messages name the environment variable only; a value could be a secret pasted into the
  // wrong place.
  public IdentityProperties {
    if (kakao.enabled()) {
      requireText(kakao.clientId(), "KAKAO_REST_API_KEY");
      requireText(kakao.clientSecret(), "KAKAO_CLIENT_SECRET");
      if (!isOrigin(publicAppOrigin)) {
        throw new IllegalStateException(
            "PUBLIC_APP_ORIGIN must look like https://host[:port] when Kakao login is enabled");
      }
    }
  }

  public record Kakao(
      boolean enabled,
      String clientId,
      String clientSecret,
      String authorizationUri,
      String tokenUri,
      String userInfoUri,
      Duration timeout) {

    @Override
    public String toString() {
      return "Kakao[enabled=" + enabled + ", clientSecret=***]";
    }
  }

  private static void requireText(@Nullable String value, String variable) {
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(variable + " is required when Kakao login is enabled");
    }
  }

  private static boolean isOrigin(@Nullable String value) {
    if (value == null) {
      return false;
    }
    try {
      URI uri = URI.create(value);
      return ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
          && uri.getHost() != null
          && value.equals(
              uri.getScheme()
                  + "://"
                  + uri.getHost()
                  + (uri.getPort() == -1 ? "" : ":" + uri.getPort()));
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
