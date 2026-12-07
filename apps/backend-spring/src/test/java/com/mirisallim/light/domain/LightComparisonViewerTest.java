package com.mirisallim.light.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class LightComparisonViewerTest {

  private static final ParticipantType A_TYPE = new ParticipantType(TimeAxis.SAVER, MgmtAxis.JOINT);
  private static final ParticipantType B_TYPE =
      new ParticipantType(TimeAxis.SPENDER, MgmtAxis.SEPARATE);
  private static final List<TopicKey> TOPICS =
      List.of(TopicKey.TIME_DIFFERENT, TopicKey.MGMT_DIFFERENT, TopicKey.SHORT_TERM_GOAL);

  private final LightComparison comparison =
      new LightComparison(
          5,
          3,
          TaglineTier.MOST,
          A_TYPE,
          B_TYPE,
          TOPICS,
          List.of(
              new QuestionPair("spending_style", 2, 1, 1, 2),
              new QuestionPair("shared_expense", 3, null, 0, 3)));

  @Test
  void viewerASeesOwnPerspective() {
    ViewerResult result = comparison.forViewer(Role.A);

    assertThat(result.myType()).isEqualTo(A_TYPE);
    assertThat(result.partnerType()).isEqualTo(B_TYPE);
    assertThat(result.questions())
        .containsExactly(
            new ViewerQuestion("spending_style", 2, 1, 1, true, false),
            new ViewerQuestion("shared_expense", 3, null, 0, false, false));
  }

  @Test
  void viewerBSeesSwappedPerspective() {
    ViewerResult result = comparison.forViewer(Role.B);

    assertThat(result.myType()).isEqualTo(B_TYPE);
    assertThat(result.partnerType()).isEqualTo(A_TYPE);
    assertThat(result.questionCount()).isEqualTo(5);
    assertThat(result.mutualHitCount()).isEqualTo(3);
    assertThat(result.tagline()).isEqualTo(TaglineTier.MOST);
    assertThat(result.topics()).isEqualTo(TOPICS);
    assertThat(result.questions())
        .containsExactly(
            new ViewerQuestion("spending_style", 1, 2, 2, true, false),
            new ViewerQuestion("shared_expense", null, 3, 3, true, false));
  }

  @Test
  void matchNeedsBothAnswers() {
    LightComparison sameAnswers =
        new LightComparison(
            5,
            0,
            TaglineTier.NONE,
            A_TYPE,
            A_TYPE,
            TOPICS,
            List.of(
                new QuestionPair("spending_style", 2, 2, null, null),
                new QuestionPair("shared_expense", null, null, null, null)));

    assertThat(sameAnswers.forViewer(Role.B).questions())
        .containsExactly(
            new ViewerQuestion("spending_style", 2, 2, null, false, true),
            new ViewerQuestion("shared_expense", null, null, null, false, false));
  }
}
