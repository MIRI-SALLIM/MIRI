package com.mirisallim.identity.web.security;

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
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

final class AccountTokenFilter extends OncePerRequestFilter {

  private static final RequestMatcher LOGIN_PATHS =
      new OrRequestMatcher(
          PathPatternRequestMatcher.withDefaults().matcher(UserSecurityConfig.LOGIN_START),
          PathPatternRequestMatcher.withDefaults().matcher(UserSecurityConfig.LOGIN_CALLBACK));

  private final AuthenticationManager authenticationManager;
  private final SecurityContextHolderStrategy contexts =
      SecurityContextHolder.getContextHolderStrategy();

  AccountTokenFilter(AuthenticationManager authenticationManager) {
    this.authenticationManager = authenticationManager;
  }

  // Logging in does not depend on who is logged in now, so a failing lookup must not stop it.
  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return LOGIN_PATHS.matches(request);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Cookie cookie = WebUtils.getCookie(request, AccountCookies.NAME);
    if (cookie != null) {
      try {
        SecurityContext context = contexts.createEmptyContext();
        context.setAuthentication(
            authenticationManager.authenticate(
                AccountTokenAuthentication.unauthenticated(cookie.getValue())));
        contexts.setContext(context);
      } catch (AuthenticationException e) {
        // A stale or replaced cookie must not block the public endpoints. Protected ones still
        // answer 401 because the request stays anonymous.
      }
    }
    chain.doFilter(request, response);
  }
}
