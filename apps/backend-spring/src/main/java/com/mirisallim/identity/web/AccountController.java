package com.mirisallim.identity.web;

import com.mirisallim.identity.application.AuthenticatedUser;
import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.application.UserSessionService;
import com.mirisallim.identity.web.security.AccountCookies;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AccountController {

  private final UserSessionService sessions;
  private final AccountCookies cookies;
  private final IdentityProperties properties;

  AccountController(
      UserSessionService sessions, AccountCookies cookies, IdentityProperties properties) {
    this.sessions = sessions;
    this.cookies = cookies;
    this.properties = properties;
  }

  @GetMapping("/me")
  AccountResponse me(@AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedUser user) {
    return AccountResponse.from(user);
  }

  @GetMapping("/providers")
  ProvidersResponse providers() {
    return new ProvidersResponse(properties.kakao().enabled());
  }

  // Open to everyone so that logging out with an expired session still clears the cookie.
  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void logout(
      @CookieValue(name = AccountCookies.NAME, required = false) @Parameter(hidden = true)
          @Nullable String token,
      HttpServletResponse response) {
    if (token != null) {
      sessions.logout(token);
    }
    response.addHeader(HttpHeaders.SET_COOKIE, cookies.clear().toString());
  }
}
