package com.mirisallim.light.web;

import com.mirisallim.light.domain.LightInput;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record SaveInputRequest(
    @NotNull @Size(max = 20) List<@Nullable @Min(0) @Max(3) Integer> answers,
    @NotNull @Size(max = 20) List<@Nullable @Min(0) @Max(3) Integer> guesses) {

  LightInput toInput() {
    return new LightInput(answers, guesses);
  }
}
