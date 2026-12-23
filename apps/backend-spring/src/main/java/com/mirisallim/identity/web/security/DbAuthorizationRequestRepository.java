package com.mirisallim.identity.web.security;

import com.mirisallim.common.security.SecureTokens;
import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.application.LoginChallenge;
import com.mirisallim.identity.application.LoginChallengeService;
import com.mirisallim.identity.domain.ReturnToPolicy;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.endpoint.PkceParameterNames;
import org.springframework.web.util.WebUtils;

// Keeps the login attempt in PostgreSQL instead of an HTTP session. The browser cookie ties the
// attempt to the browser that started it, so a state leaked to someone else is useless.
final class DbAuthorizationRequestRepository
    implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

  static final String RETURN_TO = DbAuthorizationRequestRepository.class.getName() + ".RETURN_TO";

  private static final String BROWSER_COOKIE = "mrs_oauth_browser";
  private static final String BROWSER_COOKIE_PATH = "/api/v1/auth/kakao";

  private final LoginChallengeService challenges;
  private final SecureTokens tokens;
  private final IdentityProperties properties;
  private final ClientRegistration kakao;

  DbAuthorizationRequestRepository(
      LoginChallengeService challenges,
      SecureTokens tokens,
      IdentityProperties properties,
      ClientRegistration kakao) {
    this.challenges = challenges;
    this.tokens = tokens;
    this.properties = properties;
    this.kakao = kakao;
  }

  // A state is only ever read by consuming it.
  @Override
  public @Nullable OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
    return null;
  }

  @Override
  public void saveAuthorizationRequest(
      OAuth2AuthorizationRequest authorizationRequest,
      HttpServletRequest request,
      HttpServletResponse response) {
    String browserToken = tokens.newToken();
    String codeVerifier = authorizationRequest.getAttribute(PkceParameterNames.CODE_VERIFIER);
    String returnTo = ReturnToPolicy.sanitize(request.getParameter("returnTo"));
    request.setAttribute(RETURN_TO, returnTo);
    challenges.save(authorizationRequest.getState(), browserToken, codeVerifier, returnTo);
    addBrowserCookie(response, browserToken, properties.challengeTtl());
  }

  // Spring calls this only for a callback that carries a state.
  @Override
  public @Nullable OAuth2AuthorizationRequest removeAuthorizationRequest(
      HttpServletRequest request, HttpServletResponse response) {
    String state = request.getParameter(OAuth2ParameterNames.STATE);
    Cookie browser = WebUtils.getCookie(request, BROWSER_COOKIE);
    if (browser == null) {
      return null;
    }
    Optional<LoginChallenge> consumed = consume(state, browser.getValue());
    if (consumed.isEmpty()) {
      // The cookie stays: it may belong to a login started later in another tab.
      return null;
    }
    LoginChallenge challenge = consumed.get();
    addBrowserCookie(response, "", Duration.ZERO);
    request.setAttribute(RETURN_TO, challenge.returnTo());
    return OAuth2AuthorizationRequest.authorizationCode()
        .clientId(kakao.getClientId())
        .authorizationUri(kakao.getProviderDetails().getAuthorizationUri())
        .redirectUri(kakao.getRedirectUri())
        .scopes(kakao.getScopes())
        .state(state)
        .attributes(attributes -> {
          attributes.put(OAuth2ParameterNames.REGISTRATION_ID, kakao.getRegistrationId());
          attributes.put(PkceParameterNames.CODE_VERIFIER, challenge.codeVerifier());
        })
        .build();
  }

  // Only authentication exceptions reach the failure handler that sends the browser back to login.
  private Optional<LoginChallenge> consume(String state, String browserToken) {
    try {
      return challenges.consume(state, browserToken);
    } catch (DataAccessException e) {
      throw new AuthenticationServiceException("Login state could not be read", e);
    }
  }

  private void addBrowserCookie(HttpServletResponse response, String value, Duration maxAge) {
    response.addHeader(
        HttpHeaders.SET_COOKIE,
        ResponseCookie.from(BROWSER_COOKIE, value)
            .httpOnly(true)
            .secure(properties.cookieSecure())
            .sameSite("Lax")
            .path(BROWSER_COOKIE_PATH)
            .maxAge(maxAge)
            .build()
            .toString());
  }
}
