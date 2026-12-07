package com.mirisallim.light.domain;

public record LightQuestionLayout(
    int questionCount,
    int optionCount,
    String spendingStyleId,
    int spendingStyleIndex,
    String sharedExpenseId,
    int sharedExpenseIndex) {}
