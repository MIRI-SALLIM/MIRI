package com.mirisallim.light.domain;

import java.util.List;
import java.util.Objects;

public record LightComparison(
    int questionCount,
    int mutualHitCount,
    TaglineTier tagline,
    ParticipantType aType,
    ParticipantType bType,
    List<TopicKey> topics,
    List<QuestionPair> pairs) {

  public LightComparison {
    topics = List.copyOf(topics);
    pairs = List.copyOf(pairs);
  }

  public ViewerResult forViewer(Role viewer) {
    boolean isA = viewer == Role.A;
    List<ViewerQuestion> questions =
        pairs.stream()
            .map(pair ->
                isA
                    ? view(pair.questionId(), pair.aAnswer(), pair.bAnswer(), pair.aGuess())
                    : view(pair.questionId(), pair.bAnswer(), pair.aAnswer(), pair.bGuess()))
            .toList();
    return new ViewerResult(
        questionCount,
        mutualHitCount,
        tagline,
        isA ? aType : bType,
        isA ? bType : aType,
        topics,
        questions);
  }

  private static ViewerQuestion view(
      String questionId, Integer myAnswer, Integer partnerAnswer, Integer myGuess) {
    return new ViewerQuestion(
        questionId,
        myAnswer,
        partnerAnswer,
        myGuess,
        bothEqual(myGuess, partnerAnswer),
        bothEqual(myAnswer, partnerAnswer));
  }

  private static boolean bothEqual(Integer left, Integer right) {
    return left != null && Objects.equals(left, right);
  }
}
