package com.mirisallim.identity.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mirisallim.common.ratelimit.RateLimitRule;
import com.mirisallim.identity.application.IdentityProperties.Kakao;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IdentityPropertiesTest {

  private static final String SECRET = "very-secret-value";

  @Test
  void disabledKakaoNeedsNoCredentials() {
    assertThatCode(() -> properties("", kakao(false, "", ""))).doesNotThrowAnyException();
  }

  @Test
  void enabledKakaoWithCredentialsIsAccepted() {
    assertThatCode(() -> properties("https://app.example", kakao(true, "key", SECRET)))
        .doesNotThrowAnyException();
    assertThatCode(() -> properties("http://localhost:5173", kakao(true, "key", SECRET)))
        .doesNotThrowAnyException();
  }

  @Test
  void enabledKakaoWithoutSecretFailsFast() {
    assertThatThrownBy(() -> properties("https://app.example", kakao(true, "key", " ")))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("KAKAO_CLIENT_SECRET");
    assertThatThrownBy(() -> properties("https://app.example", kakao(true, "", SECRET)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("KAKAO_REST_API_KEY")
        .hasMessageNotContaining(SECRET);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "app.example",
        "ftp://app.example",
        "https://app.example/",
        "https://app.example/path",
        "https://app.example?x=1",
        "https://app.example#x",
        "https://user@app.example",
        "https://"
      })
  void originWithPathOrTrailingSlashFailsFast(String origin) {
    assertThatThrownBy(() -> properties(origin, kakao(true, "key", SECRET)))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("PUBLIC_APP_ORIGIN");
  }

  @Test
  void toStringHidesClientSecret() {
    IdentityProperties properties = properties("https://app.example", kakao(true, "key", SECRET));

    assertThat(properties.toString()).doesNotContain(SECRET);
    assertThat(properties.kakao().toString()).doesNotContain(SECRET);
  }

  private static IdentityProperties properties(String origin, Kakao kakao) {
    RateLimitRule rule = new RateLimitRule("test", 1, Duration.ofMinutes(1));
    return new IdentityProperties(
        origin, Duration.ofDays(7), Duration.ofMinutes(10), true, rule, rule, kakao);
  }

  private static Kakao kakao(boolean enabled, String clientId, String clientSecret) {
    return new Kakao(
        enabled,
        clientId,
        clientSecret,
        "https://kakao.example/authorize",
        "https://kakao.example/token",
        "https://kakao.example/me",
        Duration.ofSeconds(5));
  }
}
