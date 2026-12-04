package com.mirisallim.archfixture.clean.light.persistence;

import com.mirisallim.archfixture.clean.light.domain.Score;
import jakarta.persistence.Id;

public class ScoreRow {

  @Id private Long id;

  public Score toScore() {
    return new Score(0, null);
  }
}
