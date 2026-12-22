package com.mirisallim.identity.web.security;

import com.mirisallim.common.security.OriginCheckFilter;
import com.mirisallim.common.security.ProblemResponseWriter;
import com.mirisallim.common.security.SecurityBaselineConfig;
import com.mirisallim.common.security.SecurityProperties;
import com.mirisallim.identity.application.IdentityError;
import com.mirisallim.identity.application.UserSessionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;

@Configuration(proxyBeanMethods = false)
class UserSecurityConfig {

  static final String LOGIN_START = "/api/v1/auth/kakao/start";
  static final String LOGIN_CALLBACK = "/api/v1/auth/kakao/callback";

  // As in the Light chain, the provider and filters are not beans, so they cannot act outside
  // these paths (ADR 0013).
  @Bean
  @Order(20)
  SecurityFilterChain userFilterChain(
      HttpSecurity http,
      SecurityProperties security,
      ProblemResponseWriter writer,
      UserSessionService sessions) {
    ProviderManager accounts =
        new ProviderManager(new AccountTokenAuthenticationProvider(sessions));
    return http.securityMatcher("/api/v1/auth/**", "/api/v1/deep/**")
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(
                    HttpMethod.GET, "/api/v1/auth/providers", LOGIN_START, LOGIN_CALLBACK)
                .permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout")
                .permitAll()
                .anyRequest()
                .authenticated())
        .exceptionHandling(handling ->
            handling.authenticationEntryPoint(
                (request, response, ex) -> writer.write(response, IdentityError.AUTH_REQUIRED)))
        .headers(SecurityBaselineConfig::baselineHeaders)
        .addFilterAfter(
            new OriginCheckFilter(security.allowedOrigins(), writer), HeaderWriterFilter.class)
        .addFilterAfter(new AccountTokenFilter(accounts), OriginCheckFilter.class)
        .build();
  }
}
