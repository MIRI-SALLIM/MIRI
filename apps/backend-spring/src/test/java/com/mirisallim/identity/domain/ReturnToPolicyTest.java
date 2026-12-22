package com.mirisallim.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ReturnToPolicyTest {

  @ParameterizedTest
  @ValueSource(strings = {"/", "/me", "/deep", "/deep/join/ABC123", "/deep/input/a-b_c"})
  void allowsKnownPaths(String path) {
    assertThat(ReturnToPolicy.sanitize(path)).isEqualTo(path);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "https://evil.example",
        "//evil.example",
        "/\\evil.example",
        "/deep/../admin",
        "/deep/..",
        "/deep/./x",
        "/deep//x",
        "/deep%2F..",
        "/deep?x=1",
        "/deep#x",
        "/deeper",
        "/me/x",
        " /deep",
        "/deep ",
        "/deep/\r\nSet-Cookie: x",
        "/deep/\u007f",
        "/deep/한글",
        "/deep/",
        "/deep/x/",
        "/deep/<x>"
      })
  void fallsBackToHome(String path) {
    assertThat(ReturnToPolicy.sanitize(path)).isEqualTo("/");
  }

  @Test
  void limitsLength() {
    String longest = "/deep/" + "a".repeat(506);

    assertThat(longest).hasSize(512);
    assertThat(ReturnToPolicy.sanitize(longest)).isEqualTo(longest);
    assertThat(ReturnToPolicy.sanitize(longest + "a")).isEqualTo("/");
  }
}
