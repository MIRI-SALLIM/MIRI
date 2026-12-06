package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent.QuestionSet;
import java.util.List;

public record QuestionSetResponse(
    String version, String title, String description, List<QuestionView> questions) {

  static QuestionSetResponse from(QuestionSet set) {
    return new QuestionSetResponse(
        set.version(),
        set.title(),
        set.description(),
        set.questions().stream().map(QuestionView::from).toList());
  }
}
