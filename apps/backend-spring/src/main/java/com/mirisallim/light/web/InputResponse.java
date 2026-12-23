package com.mirisallim.light.web;

import com.mirisallim.light.domain.LightInput;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record InputResponse(List<@Nullable Integer> answers, List<@Nullable Integer> guesses) {

  static InputResponse from(LightInput input) {
    return new InputResponse(input.answers(), input.guesses());
  }
}
