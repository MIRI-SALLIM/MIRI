package com.mirisallim.identity.web.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.StringJoiner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.client.RestClientResponseException;

final class LoginFailureHandler implements AuthenticationFailureHandler {

  private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

  private final LoginRedirects redirects;

  LoginFailureHandler(LoginRedirects redirects) {
    this.redirects = redirects;
  }

  @Override
  public void onAuthenticationFailure(
      HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
      throws IOException {
    fail(request, response, classify(exception), exception);
  }

  void fail(
      HttpServletRequest request,
      HttpServletResponse response,
      LoginFailure failure,
      Throwable cause)
      throws IOException {
    log.warn("Kakao login failed: {} [{}]", failure, describe(cause));
    response.sendRedirect(redirects.failure(request, failure));
  }

  // Class names and the HTTP status only: messages can carry Kakao's response or a token.
  private static String describe(Throwable exception) {
    StringJoiner chain = new StringJoiner(" < ");
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      String name = cause.getClass().getSimpleName();
      chain.add(
          cause instanceof RestClientResponseException answer
              ? name + "(" + answer.getStatusCode().value() + ")"
              : name);
    }
    return chain.toString();
  }

  private static LoginFailure classify(AuthenticationException exception) {
    if (!(exception instanceof OAuth2AuthenticationException oauth)) {
      return LoginFailure.PROVIDER_UNAVAILABLE;
    }
    return switch (oauth.getError().getErrorCode()) {
      case OAuth2ErrorCodes.ACCESS_DENIED -> LoginFailure.LOGIN_CANCELLED;
      case OAuth2ErrorCodes.SERVER_ERROR, OAuth2ErrorCodes.TEMPORARILY_UNAVAILABLE ->
          LoginFailure.PROVIDER_UNAVAILABLE;
      default ->
          causedByOutage(oauth)
              ? LoginFailure.PROVIDER_UNAVAILABLE
              : LoginFailure.LOGIN_RESTART_REQUIRED;
    };
  }

  private static boolean causedByOutage(Throwable exception) {
    for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
      if (cause instanceof IOException) {
        return true;
      }
      if (cause instanceof RestClientResponseException answer) {
        return answer.getStatusCode().is5xxServerError()
            || answer.getStatusCode().isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS);
      }
    }
    return false;
  }
}
