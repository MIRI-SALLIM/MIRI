package com.mirisallim.identity.web.security;

import com.mirisallim.common.ratelimit.RateLimiter;
import com.mirisallim.common.security.ClientIpResolver;
import com.mirisallim.common.security.OriginCheckFilter;
import com.mirisallim.common.security.ProblemResponseWriter;
import com.mirisallim.common.security.SecureTokens;
import com.mirisallim.common.security.SecurityBaselineConfig;
import com.mirisallim.common.security.SecurityProperties;
import com.mirisallim.identity.application.IdentityError;
import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.application.LoginChallengeService;
import com.mirisallim.identity.application.UserSessionService;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.HeaderWriterFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

@Configuration(proxyBeanMethods = false)
class UserSecurityConfig {

  static final String LOGIN_START = "/api/v1/auth/kakao/start";
  static final String LOGIN_CALLBACK = "/api/v1/auth/kakao/callback";

  static final RequestMatcher PUBLIC_REQUESTS =
      new OrRequestMatcher(
          get("/api/v1/auth/providers"),
          get(LOGIN_START),
          get(LOGIN_CALLBACK),
          PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/v1/auth/logout"));

  // As in the Light chain, the provider and filters are not beans, so they cannot act outside
  // these paths (ADR 0013).
  @Bean
  @Order(20)
  SecurityFilterChain userFilterChain(
      HttpSecurity http,
      SecurityProperties security,
      ProblemResponseWriter writer,
      UserSessionService sessions,
      LoginChallengeService challenges,
      SecureTokens tokens,
      AccountCookies cookies,
      RateLimiter rateLimiter,
      ClientIpResolver clientIps,
      IdentityProperties properties) {
    ProviderManager accounts =
        new ProviderManager(new AccountTokenAuthenticationProvider(sessions));
    http.securityMatcher("/api/v1/auth/**", "/api/v1/deep/**")
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .authorizeHttpRequests(
            auth -> auth.requestMatchers(PUBLIC_REQUESTS).permitAll().anyRequest().authenticated())
        .exceptionHandling(handling ->
            handling.authenticationEntryPoint(
                (request, response, ex) -> writer.write(response, IdentityError.AUTH_REQUIRED)))
        .headers(SecurityBaselineConfig::baselineHeaders)
        .addFilterAfter(
            new OriginCheckFilter(security.allowedOrigins(), writer), HeaderWriterFilter.class)
        .addFilterAfter(new AccountTokenFilter(accounts), OriginCheckFilter.class);
    // Without the login filters, both login paths fall through to MVC and answer 404.
    if (properties.kakao().enabled()) {
      ClientRegistration kakao = KakaoClientConfig.registration(properties);
      LoginRedirects redirects = new LoginRedirects(properties);
      LoginFailureHandler failures = new LoginFailureHandler(redirects);
      http.addFilterBefore(
          new LoginRateLimitFilter(rateLimiter, clientIps, properties, failures),
          OAuth2AuthorizationRequestRedirectFilter.class);
      configureKakaoLogin(
          http,
          kakao,
          properties.kakao().timeout(),
          new DbAuthorizationRequestRepository(challenges, tokens, properties, kakao),
          new LoginSuccessHandler(sessions, cookies, redirects, failures),
          failures);
    }
    return http.build();
  }

  private static void configureKakaoLogin(
      HttpSecurity http,
      ClientRegistration kakao,
      Duration timeout,
      DbAuthorizationRequestRepository loginAttempts,
      LoginSuccessHandler successes,
      LoginFailureHandler failures) {
    ClientRegistrationRepository registrations = new InMemoryClientRegistrationRepository(kakao);
    ClientHttpRequestFactory requests = KakaoClientConfig.requests(timeout);
    http.oauth2Login(login ->
        login
            .clientRegistrationRepository(registrations)
            .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
            .authorizationEndpoint(endpoint ->
                endpoint
                    .authorizationRequestResolver(
                        new KakaoAuthorizationRequestResolver(registrations))
                    .authorizationRequestRepository(loginAttempts))
            .redirectionEndpoint(endpoint -> endpoint.baseUri(LOGIN_CALLBACK))
            .tokenEndpoint(endpoint ->
                endpoint.accessTokenResponseClient(KakaoClientConfig.tokenClient(requests)))
            .userInfoEndpoint(endpoint -> endpoint.userService(new KakaoUserService(requests)))
            .successHandler(successes)
            .failureHandler(failures)
            .withObjectPostProcessor(startFailuresGoTo(failures)));
  }

  // The filter behind the start path has its own failure handler, which answers a bare 500.
  private static ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter> startFailuresGoTo(
      LoginFailureHandler failures) {
    return new ObjectPostProcessor<>() {
      @Override
      public <O extends OAuth2AuthorizationRequestRedirectFilter> O postProcess(O filter) {
        filter.setAuthenticationFailureHandler(failures);
        return filter;
      }
    };
  }

  private static RequestMatcher get(String path) {
    return PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, path);
  }
}
