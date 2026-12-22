package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.IssuedLogin;
import com.mirisallim.identity.application.UserSessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

final class LoginSuccessHandler implements AuthenticationSuccessHandler {

  private final UserSessionService sessions;
  private final AccountCookies cookies;
  private final LoginRedirects redirects;
  private final LoginFailureHandler failures;

  LoginSuccessHandler(
      UserSessionService sessions,
      AccountCookies cookies,
      LoginRedirects redirects,
      LoginFailureHandler failures) {
    this.sessions = sessions;
    this.cookies = cookies;
    this.redirects = redirects;
    this.failures = failures;
  }

  @Override
  public void onAuthenticationSuccess(
      HttpServletRequest request, HttpServletResponse response, Authentication authentication)
      throws IOException {
    KakaoUser user = (KakaoUser) authentication.getPrincipal();
    IssuedLogin login;
    try {
      login = sessions.login(user.profile());
    } catch (RuntimeException e) {
      // This runs in a filter, where an uncaught error would leave the browser on a bare 500 page.
      failures.fail(request, response, LoginFailure.PROVIDER_UNAVAILABLE, e);
      return;
    }
    response.addHeader(
        HttpHeaders.SET_COOKIE, cookies.issue(login.token(), login.expiresAt()).toString());
    response.sendRedirect(redirects.success(request));
  }
}
