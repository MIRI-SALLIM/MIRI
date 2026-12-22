package com.mirisallim.identity.web.security;

import com.mirisallim.identity.application.IdentityProperties;
import com.mirisallim.identity.domain.ReturnToPolicy;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import org.springframework.web.util.UriUtils;

// Every address is absolute and starts with the configured origin, so the request's Host header
// never decides where the browser goes.
final class LoginRedirects {

  private final String origin;

  LoginRedirects(IdentityProperties properties) {
    this.origin = properties.publicAppOrigin();
  }

  String success(HttpServletRequest request) {
    return origin + returnTo(request);
  }

  String failure(HttpServletRequest request, LoginFailure failure) {
    String location = origin + "/login?error=" + failure;
    String returnTo = returnTo(request);
    return returnTo.equals(ReturnToPolicy.HOME)
        ? location
        : location + "&returnTo=" + UriUtils.encode(returnTo, StandardCharsets.UTF_8);
  }

  private static String returnTo(HttpServletRequest request) {
    return request.getAttribute(DbAuthorizationRequestRepository.RETURN_TO)
            instanceof String returnTo
        ? returnTo
        : ReturnToPolicy.HOME;
  }
}
