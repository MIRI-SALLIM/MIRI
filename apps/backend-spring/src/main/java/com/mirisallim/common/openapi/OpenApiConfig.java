package com.mirisallim.common.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

  @Bean
  OpenAPI openApi() {
    return new OpenAPI().info(new Info().title("미리살림 API").version("v1"));
  }

  @Bean
  RecordNullabilityConverter recordNullabilityConverter() {
    return new RecordNullabilityConverter();
  }
}
