package com.mirisallim.light.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record LightInput(List<Integer> answers, List<Integer> guesses) {

  public LightInput {
    answers = Collections.unmodifiableList(new ArrayList<>(answers));
    guesses = Collections.unmodifiableList(new ArrayList<>(guesses));
  }

  public static LightInput empty(int questionCount) {
    List<Integer> nulls = Collections.nCopies(questionCount, null);
    return new LightInput(nulls, nulls);
  }

  public boolean fits(int questionCount, int optionCount) {
    return fits(answers, questionCount, optionCount) && fits(guesses, questionCount, optionCount);
  }

  private static boolean fits(List<Integer> values, int questionCount, int optionCount) {
    return values.size() == questionCount
        && values.stream().allMatch(v -> v == null || (v >= 0 && v < optionCount));
  }
}
