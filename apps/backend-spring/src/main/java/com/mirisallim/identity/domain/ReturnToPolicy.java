package com.mirisallim.identity.domain;

import org.jspecify.annotations.Nullable;

// Decides where a finished login may send the browser. Anything outside the known screens becomes
// the home page, so the login flow cannot be used as an open redirect.
public final class ReturnToPolicy {

  public static final String HOME = "/";
  private static final int MAX_LENGTH = 512;
  private static final String FORBIDDEN_CHARACTERS = "%\\?#";

  private ReturnToPolicy() {}

  public static String sanitize(@Nullable String requested) {
    return requested != null && isAllowed(requested) ? requested : HOME;
  }

  private static boolean isAllowed(String path) {
    if (path.length() > MAX_LENGTH || !path.chars().allMatch(ReturnToPolicy::isPlain)) {
      return false;
    }
    if (path.equals(HOME) || path.equals("/me") || path.equals("/deep")) {
      return true;
    }
    return path.startsWith("/deep/") && !hasUnsafeSegment(path);
  }

  private static boolean isPlain(int character) {
    return character > ' ' && character != 0x7f && FORBIDDEN_CHARACTERS.indexOf(character) < 0;
  }

  private static boolean hasUnsafeSegment(String path) {
    if (path.contains("//")) {
      return true;
    }
    for (String segment : path.split("/")) {
      if (segment.equals(".") || segment.equals("..")) {
        return true;
      }
    }
    return false;
  }
}
