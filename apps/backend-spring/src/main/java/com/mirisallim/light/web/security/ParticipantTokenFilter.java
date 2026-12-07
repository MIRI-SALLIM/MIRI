package com.mirisallim.light.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

final class ParticipantTokenFilter extends OncePerRequestFilter {

  private final AuthenticationManager authenticationManager;
  private final SecurityContextHolderStrategy contexts =
      SecurityContextHolder.getContextHolderStrategy();

  ParticipantTokenFilter(AuthenticationManager authenticationManager) {
    this.authenticationManager = authenticationManager;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Cookie cookie = WebUtils.getCookie(request, ParticipantCookies.NAME);
    if (cookie != null) {
      try {
        SecurityContext context = contexts.createEmptyContext();
        context.setAuthentication(
            authenticationManager.authenticate(
                ParticipantTokenAuthentication.unauthenticated(cookie.getValue())));
        contexts.setContext(context);
      } catch (AuthenticationException e) {
        // A stale or replaced cookie must not block the public endpoints. Protected ones still
        // answer 401 because the request stays anonymous.
      }
    }
    chain.doFilter(request, response);
  }
}
