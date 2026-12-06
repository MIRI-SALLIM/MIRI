package com.mirisallim.light.domain;

public record ViewerQuestion(
    String questionId,
    Integer myAnswer,
    Integer partnerAnswer,
    Integer myGuess,
    boolean hit,
    boolean match) {}
