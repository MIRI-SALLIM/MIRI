package com.mirisallim.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TokenHasherTest {

  private static final String PEPPER = "p".repeat(32);

  private static TokenHasher hasher(String pepper) {
    return new TokenHasher(new SecurityProperties(Set.of(), pepper, List.of()));
  }

  @Test
  void sameInputSameDigest() {
    assertThat(hasher(PEPPER).hash("token")).isEqualTo(hasher(PEPPER).hash("token"));
  }

  @Test
  void differentPepperDifferentDigest() {
    assertThat(hasher(PEPPER).hash("token")).isNotEqualTo(hasher("q".repeat(32)).hash("token"));
  }

  @Test
  void digestIsLowerHex64() {
    assertThat(hasher(PEPPER).hash("token")).matches("[0-9a-f]{64}");
  }

  @Test
  void shortPepperFailsFast() {
    assertThatThrownBy(() -> hasher("p".repeat(31))).isInstanceOf(IllegalStateException.class);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = "                                ")
  void blankPepperFailsFast(String pepper) {
    assertThatThrownBy(() -> hasher(pepper)).isInstanceOf(IllegalStateException.class);
  }
}
