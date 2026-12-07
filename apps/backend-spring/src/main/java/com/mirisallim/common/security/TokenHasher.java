package com.mirisallim.common.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class TokenHasher {

  private static final String ALGORITHM = "HmacSHA256";
  private static final int MIN_PEPPER_LENGTH = 32;

  private final SecretKeySpec key;

  public TokenHasher(SecurityProperties properties) {
    String pepper = properties.tokenPepper();
    if (pepper == null || pepper.isBlank() || pepper.length() < MIN_PEPPER_LENGTH) {
      throw new IllegalStateException(
          "mirisallim.security.token-pepper (TOKEN_PEPPER) must be at least "
              + MIN_PEPPER_LENGTH
              + " characters");
    }
    this.key = new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), ALGORITHM);
  }

  public String hash(String value) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(ALGORITHM + " is unavailable", e);
    }
  }
}
