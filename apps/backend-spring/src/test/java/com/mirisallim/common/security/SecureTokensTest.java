package com.mirisallim.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class SecureTokensTest {

  private final SecureTokens tokens = new SecureTokens();

  @Test
  void tokenIs43UrlSafeChars() {
    assertThat(tokens.newToken()).matches("[A-Za-z0-9_-]{43}");
  }

  @Test
  void tokensDiffer() {
    Set<String> issued = Stream.generate(tokens::newToken).limit(1_000).collect(Collectors.toSet());

    assertThat(issued).hasSize(1_000);
  }
}
