package com.mirisallim.light.web.security;

import com.mirisallim.common.security.OriginCheckFilter;
import com.mirisallim.common.security.ProblemResponseWriter;
import com.mirisallim.common.security.SecurityBaselineConfig;
import com.mirisallim.common.security.SecurityProperties;
import com.mirisallim.light.application.LightError;
import com.mirisallim.light.application.ParticipantAuthenticator;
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
class LightSecurityConfig {

  // The provider and filter are built here rather than declared as beans. A lone
  // AuthenticationProvider bean becomes Boot's global AuthenticationManager, and a Filter bean is
  // registered for every request; either would reach past /api/v1/light (ADR 0013).
  @Bean
  @Order(10)
  SecurityFilterChain lightFilterChain(
      HttpSecurity http,
      SecurityProperties security,
      ProblemResponseWriter writer,
      ParticipantAuthenticator authenticator) {
    ProviderManager participants =
        new ProviderManager(new ParticipantTokenAuthenticationProvider(authenticator));
    return http.securityMatcher("/api/v1/light/**")
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(HttpMethod.GET, "/api/v1/light/questions")
                .permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/light/sessions")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/light/invitations/*")
                .permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/light/invitations/*/join")
                .permitAll()
                .anyRequest()
                .authenticated())
        .exceptionHandling(handling ->
            handling.authenticationEntryPoint((request, response, ex) ->
                writer.write(response, LightError.PARTICIPANT_UNAUTHORIZED)))
        .headers(SecurityBaselineConfig::baselineHeaders)
        .addFilterAfter(
            new OriginCheckFilter(security.allowedOrigins(), writer), HeaderWriterFilter.class)
        .addFilterAfter(new ParticipantTokenFilter(participants), OriginCheckFilter.class)
        .build();
  }
}
