package com.mirisallim.light.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.mirisallim.light.application.LightContent.QuestionSet;
import com.mirisallim.light.application.LightContent.TypeCopy;
import com.mirisallim.light.domain.LightQuestionLayout;
import com.mirisallim.light.domain.MgmtAxis;
import com.mirisallim.light.domain.ParticipantType;
import com.mirisallim.light.domain.TaglineTier;
import com.mirisallim.light.domain.TimeAxis;
import com.mirisallim.light.domain.TopicKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

class LightContentTest {

  private final LightContent content = new LightContent(JsonMapper.builder().build());

  @Test
  void layoutFindsIndexesById() {
    LightQuestionLayout layout = content.layout();

    assertThat(layout.questionCount()).isEqualTo(5);
    assertThat(layout.optionCount()).isEqualTo(4);
    assertThat(layout.spendingStyleId()).isEqualTo("spending_style");
    assertThat(layout.spendingStyleIndex()).isEqualTo(2);
    assertThat(layout.sharedExpenseId()).isEqualTo("shared_expense");
    assertThat(layout.sharedExpenseIndex()).isEqualTo(4);
  }

  @Test
  void everyTypeTaglineTopicHasCopy() {
    for (TimeAxis time : TimeAxis.values()) {
      for (MgmtAxis mgmt : MgmtAxis.values()) {
        ParticipantType type = new ParticipantType(time, mgmt);
        TypeCopy copy = content.typeCopy(type);
        assertThat(copy.typeCode()).isEqualTo(type.code());
        assertThat(
                new String[] {
                  copy.typeName(),
                  copy.typeDescription(),
                  copy.recommendation(),
                  copy.time(),
                  copy.timeLabel(),
                  copy.timeDescription(),
                  copy.mgmt(),
                  copy.mgmtLabel(),
                  copy.mgmtDescription()
                })
            .allSatisfy(text -> assertThat(text).isNotBlank());
      }
    }
    for (TaglineTier tier : TaglineTier.values()) {
      assertThat(content.tagline(tier)).isNotBlank();
    }
    for (TopicKey topic : TopicKey.values()) {
      assertThat(content.topic(topic)).isNotBlank();
    }
    assertThat(content.typeCopy(new ParticipantType(TimeAxis.SAVER, MgmtAxis.JOINT)).typeName())
        .isEqualTo("함께 모으는 든든한 동반자형");
  }

  @Test
  void questionsHaveFourOptionsAndNoRep() throws IOException {
    QuestionSet set = content.questions("light-v1").orElseThrow();

    assertThat(set.questions())
        .hasSize(5)
        .allSatisfy(question -> assertThat(question.options()).hasSize(4));
    assertThat(set.questions().getFirst().id()).isEqualTo("monthly_income");
    assertThat(
            new ClassPathResource("light/questions-light-v1.json")
                .getContentAsString(StandardCharsets.UTF_8))
        .doesNotContain("\"rep\"");
    assertThat(content.questions("nope")).isEmpty();
  }

  @Test
  void comparisonLabelsComeFromTheQuestionSet() {
    assertThat(content.questionText("shared_expense")).isEqualTo("결혼 후 부부의 돈 관리는 어떤 방식을 선호하시나요?");
    assertThat(content.optionLabel("spending_style", 0)).isEqualTo("현재 삶과 소비 우선");
    assertThat(content.optionLabel("shared_expense", 3)).isEqualTo("완전 통합 공동 관리");
  }
}
