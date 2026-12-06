package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent;
import com.mirisallim.light.application.LightError;
import com.mirisallim.light.application.LightException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light")
class LightQuestionController {

  private final LightContent content;

  LightQuestionController(LightContent content) {
    this.content = content;
  }

  @GetMapping("/questions")
  QuestionSetResponse questions(@RequestParam(defaultValue = "light-v1") String version) {
    return content
        .questions(version)
        .map(QuestionSetResponse::from)
        .orElseThrow(() -> new LightException(LightError.QUESTION_SET_NOT_FOUND));
  }
}
