package com.mirisallim.light.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class LightInputTest {

  @Test
  void fitsChecksLengthAndRange() {
    List<Integer> five = List.of(0, 1, 2, 3, 0);

    assertThat(new LightInput(five, five).fits(5, 4)).isTrue();
    assertThat(new LightInput(List.of(0, 1, 2, 3), five).fits(5, 4)).isFalse();
    assertThat(new LightInput(five, List.of(0, 1, 2, 3)).fits(5, 4)).isFalse();
    assertThat(new LightInput(List.of(0, 1, 2, 3, 4), five).fits(5, 4)).isFalse();
    assertThat(new LightInput(five, List.of(0, 1, 2, -1, 0)).fits(5, 4)).isFalse();
    assertThat(new LightInput(Arrays.asList(null, 1, null, 3, null), five).fits(5, 4)).isTrue();
  }

  @Test
  void emptyIsAllNullAndFits() {
    LightInput empty = LightInput.empty(5);

    assertThat(empty.answers()).hasSize(5).containsOnlyNulls();
    assertThat(empty.guesses()).hasSize(5).containsOnlyNulls();
    assertThat(empty.fits(5, 4)).isTrue();
  }

  @Test
  void isIsolatedFromCallerLists() {
    List<Integer> answers = new ArrayList<>(List.of(0, 1, 2, 3, 0));
    LightInput input = new LightInput(answers, answers);

    answers.set(0, 3);

    assertThat(input.answers()).startsWith(0);
    assertThatThrownBy(() -> input.answers().set(0, 1))
        .isInstanceOf(UnsupportedOperationException.class);
  }
}
