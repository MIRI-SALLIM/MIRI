package com.mirisallim.light.web;

import com.mirisallim.light.application.LightContent;
import com.mirisallim.light.domain.ViewerResult;
import java.util.List;

public record LightResultView(
    int questionCount,
    int mutualHitCount,
    String tagline,
    TypeView myType,
    TypeView partnerType,
    List<String> discussionTopics,
    List<ComparisonView> questions) {

  static LightResultView from(ViewerResult result, LightContent content) {
    return new LightResultView(
        result.questionCount(),
        result.mutualHitCount(),
        content.tagline(result.tagline()),
        TypeView.from(content.typeCopy(result.myType())),
        TypeView.from(content.typeCopy(result.partnerType())),
        result.topics().stream().map(content::topic).toList(),
        result.questions().stream()
            .map(question -> ComparisonView.from(question, content))
            .toList());
  }
}
