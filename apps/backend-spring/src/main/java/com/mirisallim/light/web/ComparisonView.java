package com.mirisallim.light.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.mirisallim.light.application.LightContent;
import com.mirisallim.light.domain.ViewerQuestion;
import org.jspecify.annotations.Nullable;

public record ComparisonView(
    String questionId,
    String questionText,
    @Nullable Integer myAnswer,
    @Nullable String myAnswerLabel,
    @Nullable Integer partnerAnswer,
    @Nullable String partnerAnswerLabel,
    @Nullable Integer myGuess,
    @JsonProperty("isHit") boolean isHit,
    @JsonProperty("isMatch") boolean isMatch) {

  static ComparisonView from(ViewerQuestion question, LightContent content) {
    String id = question.questionId();
    return new ComparisonView(
        id,
        content.questionText(id),
        question.myAnswer(),
        label(content, id, question.myAnswer()),
        question.partnerAnswer(),
        label(content, id, question.partnerAnswer()),
        question.myGuess(),
        question.hit(),
        question.match());
  }

  private static @Nullable String label(
      LightContent content, String questionId, @Nullable Integer answer) {
    return answer == null ? null : content.optionLabel(questionId, answer);
  }
}
