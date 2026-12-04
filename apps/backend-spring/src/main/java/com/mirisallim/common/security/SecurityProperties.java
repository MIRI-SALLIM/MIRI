package com.mirisallim.common.security;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("mirisallim.security")
public record SecurityProperties(Set<String> allowedOrigins) {

  public SecurityProperties {
    allowedOrigins = allowedOrigins == null ? Set.of() : Set.copyOf(allowedOrigins);
  }
}
