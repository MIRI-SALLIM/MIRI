package com.mirisallim.archfixture.clean.light.web;

import com.mirisallim.archfixture.clean.light.domain.Score;
import org.springframework.http.ResponseEntity;

public class ScoreView {

  public ResponseEntity<Score> show(Score score) {
    return ResponseEntity.ok(score);
  }
}
