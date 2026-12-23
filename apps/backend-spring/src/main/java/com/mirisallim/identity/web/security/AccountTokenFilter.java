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
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

final class AccountTokenFilter extends OncePerRequestFilter {

  private final AuthenticationManager authenticationManager;
  private final SecurityContextHolderStrategy contexts =
      SecurityContextHolder.getContextHolderStrategy();

  AccountTokenFilter(AuthenticationManager authenticationManager) {
    this.authenticationManager = authenticationManager;
  }

  // Public requests never use the account, so a failing lookup must not stop them.
  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return UserSecurityConfig.PUBLIC_REQUESTS.matches(request);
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
        // The request stays anonymous, and the chain answers 401.
      }
    }
    chain.doFilter(request, response);
  }
}
