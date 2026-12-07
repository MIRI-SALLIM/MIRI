package com.mirisallim.light.application;

import com.mirisallim.light.domain.LightResultCalculator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LightProperties.class)
public class LightDomainConfig {

  @Bean
  LightResultCalculator lightResultCalculator() {
    return new LightResultCalculator();
  }
}
