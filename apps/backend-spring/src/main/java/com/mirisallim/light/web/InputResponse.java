package com.mirisallim.light.web;

import com.mirisallim.light.domain.LightInput;
import java.util.List;

public record InputResponse(List<Integer> answers, List<Integer> guesses) {

  static InputResponse from(LightInput input) {
    return new InputResponse(input.answers(), input.guesses());
  }
}
