package com.mirisallim.light.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.random.RandomGenerator;

public final class InviteCodes {

  public static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

  private static final int LENGTH = 6;
  private static final String PREFIX = "MRS-";

  private InviteCodes() {}

  public static String generate(RandomGenerator random) {
    StringBuilder code = new StringBuilder(LENGTH);
    for (int i = 0; i < LENGTH; i++) {
      code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    }
    return code.toString();
  }

  public static Optional<String> normalize(String raw) {
    String code = raw.strip().toUpperCase(Locale.ROOT);
    if (code.startsWith(PREFIX)) {
      code = code.substring(PREFIX.length());
    }
    boolean valid = code.length() == LENGTH && code.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
    return valid ? Optional.of(code) : Optional.empty();
  }
}
