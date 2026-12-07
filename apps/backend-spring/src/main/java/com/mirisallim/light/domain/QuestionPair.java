package com.mirisallim.light.domain;

public record QuestionPair(
    String questionId, Integer aAnswer, Integer bAnswer, Integer aGuess, Integer bGuess) {}
