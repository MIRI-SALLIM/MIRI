package com.mirisallim.light.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.light.web.LightTestClient.Participant;
import com.mirisallim.support.MutableClock;
import com.mirisallim.support.MutableClockConfig;
import com.mirisallim.support.PostgresContainerConfig;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresContainerConfig.class, MutableClockConfig.class})
class LightResultIT {

  // Copied verbatim from apps/backend/services/light_result.py and apps/backend/config/
  // light_types.json, the sources the screens were built against (ADR 0009).
  private static final Map<String, String> SAVER_JOINT =
      Map.of(
          "typeCode", "saver_joint",
          "typeName", "함께 모으는 든든한 동반자형",
          "typeDescription", "두 분 모두 미래를 위한 저축을 중시하며, 자금을 함께 모아 공동의 목표를 달성하는 데 최적화된 궁합입니다.",
          "recommendation", "공동의 저축 목표(예: 내 집 마련, 비상금)를 구체적인 금액과 기간으로 설정하고, 정기적으로 재무 현황을 점검해보세요.",
          "time", "saver",
          "timeLabel", "미래대비형 (저축 우선)",
          "timeDescription", "현재의 소비보다는 미래의 안정과 목표 달성을 위해 저축과 자산 형성을 더 중요하게 생각합니다.",
          "mgmt", "joint",
          "mgmtLabel", "공동관리형 (통합 관리)",
          "mgmtDescription", "부부의 소득과 지출을 투명하게 공유하고 하나의 공동 통장으로 함께 관리하는 방식을 선호합니다.");
  private static final String SPENDER_JOINT_NAME = "함께 즐기는 욜로동반형";
  private static final String SPENDER_SEPARATE_NAME = "각자 즐기는 독립형";
  private static final String MOST_TAGLINE = "쿵짝이 잘 맞는 찰떡궁합! 서로를 꽤 깊이 이해하고 있어요.";
  private static final List<String> TOPICS =
      List.of(
          "한 분은 현재의 만족, 한 분은 미래의 안정을 중시합니다. 서로의 지출 우선순위를 존중하는 규칙을 만들어보세요.",
          "선호하는 돈 관리 방식이 일치합니다. 공용 생활비와 비상금 통장 개설 계획을 세워보세요.",
          "결혼 후 1년 내 달성하고 싶은 공통의 단기 저축 목표(예: 신혼여행 정산, 비상금 마련)를 이야기해보세요.");
  private static final String SPENDING_STYLE_TEXT = "현재의 소비와 미래의 저축 중 어느 쪽에 더 가치를 두시나요?";
  private static final String SPEND_FIRST_LABEL = "현재 삶과 소비 우선";

  @Autowired MockMvc mvc;
  @Autowired MutableClock clock;
  @Autowired JsonMapper jsonMapper;

  private LightTestClient light;

  @BeforeEach
  void setUp() {
    clock.set(MutableClockConfig.START);
    light = new LightTestClient(mvc, jsonMapper);
  }

  @Test
  void waitingResponseHasExactlyTwoFields() throws Exception {
    Participant a = light.create();
    Participant b = light.join(a);
    light.saveInput(a, "{\"answers\":[0,1,3,2,3],\"guesses\":[1,0,0,1,3]}");
    light.saveInput(b, "{\"answers\":[1,0,0,2,0],\"guesses\":[0,1,2,2,3]}");
    light.submit(a).andExpect(status().isOk());

    JsonNode forA = light.body(light.result(a).andExpect(status().isOk()));
    JsonNode forB = light.body(light.result(b).andExpect(status().isOk()));

    for (JsonNode waiting : List.of(forA, forB)) {
      assertThat(waiting.propertyNames()).containsExactlyInAnyOrder("status", "partnerCompleted");
      assertThat(waiting.get("status").asString()).isEqualTo("waiting");
    }
    assertThat(forA.get("partnerCompleted").asBoolean()).isFalse();
    assertThat(forB.get("partnerCompleted").asBoolean()).isTrue();
  }

  @Test
  void noPartnerDataLeaksBeforeReady() throws Exception {
    List<String> partnerTraces = List.of(SPEND_FIRST_LABEL, SPENDER_SEPARATE_NAME, "spender");
    String mine = "{\"answers\":[0,1,3,2,3],\"guesses\":[1,0,0,1,0]}";
    String partners = "{\"answers\":[1,0,0,2,0],\"guesses\":[0,1,3,2,3]}";

    Participant a = light.create();
    Participant b = light.join(a);
    light.saveInput(a, mine).andExpect(status().isOk());
    light.saveInput(b, partners).andExpect(status().isOk());
    assertNoTrace(a, partnerTraces);
    light.submit(b).andExpect(status().isOk());
    assertNoTrace(a, partnerTraces);

    Participant c = light.create();
    Participant d = light.join(c);
    light.saveInput(c, mine).andExpect(status().isOk());
    light.submit(c).andExpect(status().isOk());
    light.saveInput(d, partners).andExpect(status().isOk());
    assertNoTrace(c, partnerTraces);
  }

  @Test
  void readyResultIsProjectedPerViewer() throws Exception {
    Participant a = light.create();
    Participant b = light.join(a);
    light.saveInput(a, "{\"answers\":[0,1,3,2,3],\"guesses\":[1,0,0,1,3]}");
    light.saveInput(b, "{\"answers\":[1,0,0,2,3],\"guesses\":[0,1,2,2,3]}");
    light.submit(a).andExpect(status().isOk());
    light.submit(b).andExpect(status().isOk());

    JsonNode forA = light.body(light.result(a).andExpect(status().isOk()));
    JsonNode forB = light.body(light.result(b).andExpect(status().isOk()));

    assertThat(forA.propertyNames()).containsExactlyInAnyOrder("status", "result");
    assertThat(forA.get("status").asString()).isEqualTo("ready");
    assertThat(forB.get("status").asString()).isEqualTo("ready");
    JsonNode ra = forA.get("result");
    JsonNode rb = forB.get("result");

    assertThat(ra.get("questionCount").asInt()).isEqualTo(5);
    assertThat(ra.get("mutualHitCount").asInt()).isEqualTo(3);
    assertThat(ra.get("tagline").asString()).isEqualTo(MOST_TAGLINE);
    assertThat(texts(ra.get("discussionTopics"))).isEqualTo(TOPICS);
    for (String shared :
        List.of("questionCount", "mutualHitCount", "tagline", "discussionTopics")) {
      assertThat(rb.get(shared)).isEqualTo(ra.get(shared));
    }

    for (Map.Entry<String, String> field : SAVER_JOINT.entrySet()) {
      assertThat(ra.get("myType").get(field.getKey()).asString()).isEqualTo(field.getValue());
    }
    assertThat(ra.get("partnerType").get("typeName").asString()).isEqualTo(SPENDER_JOINT_NAME);
    assertThat(rb.get("myType")).isEqualTo(ra.get("partnerType"));
    assertThat(rb.get("partnerType")).isEqualTo(ra.get("myType"));

    JsonNode aSpending = ra.get("questions").get(0);
    JsonNode bSpending = rb.get("questions").get(0);
    assertThat(texts(ra.get("questions"), "questionId"))
        .containsExactly("spending_style", "shared_expense");
    assertThat(aSpending.get("questionText").asString()).isEqualTo(SPENDING_STYLE_TEXT);
    assertThat(aSpending.get("myAnswer").asInt()).isEqualTo(3);
    assertThat(aSpending.get("myAnswerLabel").asString()).isEqualTo("미래 안정과 저축 우선");
    assertThat(aSpending.get("partnerAnswer").asInt()).isEqualTo(0);
    assertThat(aSpending.get("partnerAnswerLabel").asString()).isEqualTo(SPEND_FIRST_LABEL);
    assertThat(aSpending.get("myGuess").asInt()).isEqualTo(0);
    assertThat(aSpending.get("isHit").asBoolean()).isTrue();
    assertThat(aSpending.get("isMatch").asBoolean()).isFalse();
    assertThat(bSpending.get("myAnswerLabel").asString()).isEqualTo(SPEND_FIRST_LABEL);
    assertThat(bSpending.get("myGuess").asInt()).isEqualTo(2);
    assertThat(bSpending.get("isHit").asBoolean()).isFalse();

    JsonNode aShared = ra.get("questions").get(1);
    assertThat(aShared.get("myAnswerLabel").asString()).isEqualTo("완전 통합 공동 관리");
    assertThat(aShared.get("isHit").asBoolean()).isTrue();
    assertThat(aShared.get("isMatch").asBoolean()).isTrue();
  }

  @Test
  void expiredResultIs410() throws Exception {
    Participant a = light.create();
    clock.advance(Duration.ofDays(7).plusSeconds(1));

    light
        .result(a)
        .andExpect(status().isGone())
        .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
  }

  private void assertNoTrace(Participant viewer, List<String> traces) throws Exception {
    light
        .result(viewer)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("waiting"));
    for (var call : List.of(light.status(viewer), light.result(viewer), light.input(viewer))) {
      String body = call.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
      for (String trace : traces) {
        assertThat(body).doesNotContain(trace);
      }
    }
  }

  private static List<String> texts(JsonNode array) {
    return array.valueStream().map(JsonNode::asString).toList();
  }

  private static List<String> texts(JsonNode array, String field) {
    return array.valueStream().map(node -> node.get(field).asString()).toList();
  }
}
