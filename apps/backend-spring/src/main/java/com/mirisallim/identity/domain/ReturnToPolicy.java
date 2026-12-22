package com.mirisallim.identity.domain;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

// Decides where a finished login may send the browser. Anything outside the known screens becomes
// the home page, so the login flow cannot be used as an open redirect.
public final class ReturnToPolicy {

  public static final String HOME = "/";
  private static final int MAX_LENGTH = 512;
  private static final Pattern ALLOWED = Pattern.compile("/(me|deep(/[A-Za-z0-9_-]+)*)?");

  private ReturnToPolicy() {}

  public static String sanitize(@Nullable String requested) {
    return requested != null
            && requested.length() <= MAX_LENGTH
            && ALLOWED.matcher(requested).matches()
        ? requested
        : HOME;
  }
}
