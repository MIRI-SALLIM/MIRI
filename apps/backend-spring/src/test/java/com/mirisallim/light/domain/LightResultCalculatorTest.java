package com.mirisallim.light.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class LightResultCalculatorTest {

  private static final LightQuestionLayout L =
      new LightQuestionLayout(5, 4, "spending_style", 2, "shared_expense", 4);

  private final LightResultCalculator calculator = new LightResultCalculator();

  static Stream<Arguments> axisAnswers() {
    return Stream.of(
        arguments(0, TimeAxis.SPENDER, MgmtAxis.SEPARATE),
        arguments(1, TimeAxis.SPENDER, MgmtAxis.SEPARATE),
        arguments(2, TimeAxis.SAVER, MgmtAxis.JOINT),
        arguments(3, TimeAxis.SAVER, MgmtAxis.JOINT),
        arguments(null, TimeAxis.SAVER, MgmtAxis.JOINT));
  }

  @ParameterizedTest(name = "[{index}] answer {0} -> {1}, {2}")
  @MethodSource("axisAnswers")
  void classifiesByIndexTwoAndFour(Integer answer, TimeAxis time, MgmtAxis mgmt) {
    LightInput a = new LightInput(Arrays.asList(3, 3, answer, 3, answer), nulls(5));

    LightComparison result = calculator.calculate(L, a, LightInput.empty(5));

    assertThat(result.aType()).isEqualTo(new ParticipantType(time, mgmt));
  }

  @Test
  void mutualHitRequiresBothGuessesAndNoNulls() {
    LightInput a = new LightInput(List.of(0, 1, 2, 3, 0), Arrays.asList(1, 1, 2, 0, null));
    LightInput b = new LightInput(Arrays.asList(1, 1, 2, 0, null), List.of(0, 1, 2, 0, 0));

    LightComparison result = calculator.calculate(L, a, b);

    assertThat(result.mutualHitCount()).isEqualTo(3);
    assertThat(result.questionCount()).isEqualTo(5);
  }

  @ParameterizedTest(name = "[{index}] {0} hits -> {1}")
  @CsvSource({"5, ALL", "4, MOST", "3, MOST", "2, SOME", "1, SOME", "0, NONE"})
  void taglineTiers(int hits, TaglineTier tier) {
    List<Integer> zeros = List.of(0, 0, 0, 0, 0);
    List<Integer> aGuesses =
        Stream.iterate(0, i -> i + 1).limit(5).map(i -> i < hits ? 0 : 1).toList();
    LightInput a = new LightInput(zeros, aGuesses);
    LightInput b = new LightInput(zeros, zeros);

    LightComparison result = calculator.calculate(L, a, b);

    assertThat(result.mutualHitCount()).isEqualTo(hits);
    assertThat(result.tagline()).isEqualTo(tier);
  }

  @Test
  void topicsFollowAxes() {
    LightInput saverJoint = new LightInput(List.of(0, 0, 3, 0, 3), nulls(5));
    LightInput spenderJoint = new LightInput(List.of(0, 0, 0, 0, 2), nulls(5));

    LightComparison result = calculator.calculate(L, saverJoint, spenderJoint);

    assertThat(result.aType().code()).isEqualTo("saver_joint");
    assertThat(result.bType().code()).isEqualTo("spender_joint");
    assertThat(result.topics())
        .containsExactly(TopicKey.TIME_DIFFERENT, TopicKey.MGMT_SAME, TopicKey.SHORT_TERM_GOAL);
  }

  @Test
  void topicsWhenBothAxesMatchAndDiffer() {
    LightInput spenderSeparate = new LightInput(List.of(0, 0, 1, 0, 1), nulls(5));

    assertThat(calculator.calculate(L, spenderSeparate, spenderSeparate).topics())
        .containsExactly(TopicKey.TIME_SAME, TopicKey.MGMT_SAME, TopicKey.SHORT_TERM_GOAL);
    assertThat(calculator.calculate(L, spenderSeparate, LightInput.empty(5)).topics())
        .containsExactly(
            TopicKey.TIME_DIFFERENT, TopicKey.MGMT_DIFFERENT, TopicKey.SHORT_TERM_GOAL);
  }

  @Test
  void pairsOnlyContainTwoPublicQuestions() {
    LightInput a = new LightInput(List.of(0, 1, 2, 3, 0), List.of(1, 2, 3, 0, 1));
    LightInput b = new LightInput(List.of(3, 2, 1, 0, 3), List.of(2, 1, 0, 3, 2));

    LightComparison result = calculator.calculate(L, a, b);

    assertThat(result.pairs())
        .containsExactly(
            new QuestionPair("spending_style", 2, 1, 3, 0),
            new QuestionPair("shared_expense", 0, 3, 1, 2));
  }

  @Test
  void allSkippedIsValid() {
    LightComparison result = calculator.calculate(L, LightInput.empty(5), LightInput.empty(5));

    assertThat(result.mutualHitCount()).isZero();
    assertThat(result.tagline()).isEqualTo(TaglineTier.NONE);
    assertThat(result.aType().code()).isEqualTo("saver_joint");
    assertThat(result.bType().code()).isEqualTo("saver_joint");
  }

  private static List<Integer> nulls(int count) {
    return Collections.nCopies(count, null);
  }
}
