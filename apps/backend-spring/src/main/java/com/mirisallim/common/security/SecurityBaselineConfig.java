package com.mirisallim.common.security;

import com.mirisallim.common.error.CommonError;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityBaselineConfig {

  @Bean
  @Order(Ordered.LOWEST_PRECEDENCE)
  SecurityFilterChain baselineFilterChain(
      HttpSecurity http, SecurityProperties properties, ProblemResponseWriter writer) {
    return http.sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // Replaced by SameSite=Lax cookies plus the exact Origin check below.
        .csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(HttpMethod.GET, "/actuator/health")
                .permitAll()
                .anyRequest()
                .denyAll())
        .exceptionHandling(handling ->
            handling
                .authenticationEntryPoint(
                    (request, response, ex) -> writer.write(response, CommonError.ACCESS_DENIED))
                .accessDeniedHandler(
                    (request, response, ex) -> writer.write(response, CommonError.ACCESS_DENIED)))
        .headers(SecurityBaselineConfig::baselineHeaders)
        .addFilterAfter(
            new OriginCheckFilter(properties.allowedOrigins(), writer), HeaderWriterFilter.class)
        .build();
  }

  public static void baselineHeaders(HeadersConfigurer<HttpSecurity> headers) {
    headers
        .contentSecurityPolicy(
            csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
        .httpStrictTransportSecurity(hsts -> hsts.maxAgeInSeconds(31_536_000));
  }
}
