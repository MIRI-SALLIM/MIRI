package com.mirisallim.light.domain;

import java.util.List;

public record ViewerResult(
    int questionCount,
    int mutualHitCount,
    TaglineTier tagline,
    ParticipantType myType,
    ParticipantType partnerType,
    List<TopicKey> topics,
    List<ViewerQuestion> questions) {

  public ViewerResult {
    topics = List.copyOf(topics);
    questions = List.copyOf(questions);
  }
}
