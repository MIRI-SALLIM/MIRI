package com.mirisallim.identity.web.security;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

final class KakaoAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

  private final RequestMatcher start =
      PathPatternRequestMatcher.withDefaults()
          .matcher(HttpMethod.GET, UserSecurityConfig.LOGIN_START);
  private final OAuth2AuthorizationRequestResolver delegate;

  KakaoAuthorizationRequestResolver(ClientRegistrationRepository registrations) {
    this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations);
  }

  @Override
  public @Nullable OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
    return start.matches(request)
        ? delegate.resolve(request, KakaoClientConfig.REGISTRATION_ID)
        : null;
  }

  @Override
  public @Nullable OAuth2AuthorizationRequest resolve(
      HttpServletRequest request, String registrationId) {
    return resolve(request);
  }
}
