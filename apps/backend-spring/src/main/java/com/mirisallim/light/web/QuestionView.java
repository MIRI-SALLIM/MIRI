package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent.Question;
import java.util.List;

public record QuestionView(
    String id,
    int order,
    String category,
    String target,
    String text,
    String subText,
    String type,
    List<OptionView> options) {

  static QuestionView from(Question question) {
    return new QuestionView(
        question.id(),
        question.order(),
        question.category(),
        question.target(),
        question.text(),
        question.subText(),
        question.type(),
        question.options().stream().map(OptionView::from).toList());
  }
}
