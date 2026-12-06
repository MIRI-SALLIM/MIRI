package com.mirisallim.light.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class InviteCodesTest {

  @Test
  void generatedCodesUseAlphabet() {
    Random random = new Random(42);

    Stream.generate(() -> InviteCodes.generate(random))
        .limit(1_000)
        .forEach(code -> assertThat(code).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}"));
  }

  @Test
  void normalizeAcceptsPrefixAndLowercase() {
    assertThat(InviteCodes.normalize("mrs-a7k2m9 ")).contains("A7K2M9");
    assertThat(InviteCodes.normalize("A7K2M9")).contains("A7K2M9");
  }

  @ParameterizedTest(name = "[{index}] rejects \"{0}\"")
  @ValueSource(strings = {"A7K2M", "A7K2M0", "A7K2M9X", "", "MRS-", "A7K2MO", "A7K2MI"})
  void normalizeRejects(String raw) {
    assertThat(InviteCodes.normalize(raw)).isEmpty();
  }
}
