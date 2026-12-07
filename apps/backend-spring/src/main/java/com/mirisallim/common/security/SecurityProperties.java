package com.mirisallim.common.security;

import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mirisallim.security")
public record SecurityProperties(
    Set<String> allowedOrigins, String tokenPepper, List<String> trustedProxies) {

  public SecurityProperties {
    allowedOrigins = allowedOrigins == null ? Set.of() : Set.copyOf(allowedOrigins);
    trustedProxies =
        trustedProxies == null
            ? List.of()
            : trustedProxies.stream().map(String::strip).filter(cidr -> !cidr.isEmpty()).toList();
  }
}
