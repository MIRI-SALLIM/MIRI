package com.mirisallim.light.domain;

import java.util.List;
import java.util.Objects;

public final class LightResultCalculator {

  public LightComparison calculate(LightQuestionLayout layout, LightInput a, LightInput b) {
    ParticipantType aType = classify(layout, a);
    ParticipantType bType = classify(layout, b);
    int hits = mutualHits(layout.questionCount(), a, b);
    return new LightComparison(
        layout.questionCount(),
        hits,
        tier(hits, layout.questionCount()),
        aType,
        bType,
        topics(aType, bType),
        List.of(
            pair(layout.spendingStyleId(), layout.spendingStyleIndex(), a, b),
            pair(layout.sharedExpenseId(), layout.sharedExpenseIndex(), a, b)));
  }

  // An unanswered axis question counts as option 2 (saver, joint), as the previous backend did.
  private static ParticipantType classify(LightQuestionLayout layout, LightInput input) {
    boolean spender = leansLow(input.answers().get(layout.spendingStyleIndex()));
    boolean separate = leansLow(input.answers().get(layout.sharedExpenseIndex()));
    return new ParticipantType(
        spender ? TimeAxis.SPENDER : TimeAxis.SAVER, separate ? MgmtAxis.SEPARATE : MgmtAxis.JOINT);
  }

  private static boolean leansLow(Integer answer) {
    return answer != null && answer <= 1;
  }

  private static int mutualHits(int questionCount, LightInput a, LightInput b) {
    int hits = 0;
    for (int i = 0; i < questionCount; i++) {
      if (bothEqual(a.guesses().get(i), b.answers().get(i))
          && bothEqual(b.guesses().get(i), a.answers().get(i))) {
        hits++;
      }
    }
    return hits;
  }

  private static boolean bothEqual(Integer left, Integer right) {
    return left != null && Objects.equals(left, right);
  }

  private static TaglineTier tier(int hits, int questionCount) {
    if (hits == questionCount) {
      return TaglineTier.ALL;
    }
    if (hits >= 3) {
      return TaglineTier.MOST;
    }
    return hits >= 1 ? TaglineTier.SOME : TaglineTier.NONE;
  }

  private static List<TopicKey> topics(ParticipantType a, ParticipantType b) {
    return List.of(
        a.time() == b.time() ? TopicKey.TIME_SAME : TopicKey.TIME_DIFFERENT,
        a.mgmt() == b.mgmt() ? TopicKey.MGMT_SAME : TopicKey.MGMT_DIFFERENT,
        TopicKey.SHORT_TERM_GOAL);
  }

  private static QuestionPair pair(String id, int index, LightInput a, LightInput b) {
    return new QuestionPair(
        id,
        a.answers().get(index),
        b.answers().get(index),
        a.guesses().get(index),
        b.guesses().get(index));
  }
}
