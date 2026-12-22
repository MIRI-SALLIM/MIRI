package com.mirisallim.identity.web.security;

import com.mirisallim.common.ratelimit.RateLimitRule;
import com.mirisallim.common.ratelimit.RateLimitedException;
import com.mirisallim.common.ratelimit.RateLimiter;
import com.mirisallim.common.security.ClientIpResolver;
import com.mirisallim.identity.application.IdentityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

// Runs before the login filters, so a blocked callback leaves the login state unused.
final class LoginRateLimitFilter extends OncePerRequestFilter {

  private final RequestMatcher start =
      PathPatternRequestMatcher.withDefaults()
          .matcher(HttpMethod.GET, UserSecurityConfig.LOGIN_START);
  private final RequestMatcher callback =
      PathPatternRequestMatcher.withDefaults().matcher(UserSecurityConfig.LOGIN_CALLBACK);

  private final RateLimiter rateLimiter;
  private final ClientIpResolver clientIps;
  private final IdentityProperties properties;
  private final LoginFailureHandler failures;

  LoginRateLimitFilter(
      RateLimiter rateLimiter,
      ClientIpResolver clientIps,
      IdentityProperties properties,
      LoginFailureHandler failures) {
    this.rateLimiter = rateLimiter;
    this.clientIps = clientIps;
    this.properties = properties;
    this.failures = failures;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    RateLimitRule rule = ruleFor(request);
    if (rule != null) {
      LoginFailure failure = acquire(rule, clientIps.resolve(request));
      if (failure != null) {
        failures.fail(request, response, failure);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private @Nullable RateLimitRule ruleFor(HttpServletRequest request) {
    if (start.matches(request)) {
      return properties.loginStart();
    }
    return callback.matches(request) ? properties.loginCallback() : null;
  }

  private @Nullable LoginFailure acquire(RateLimitRule rule, String ip) {
    try {
      rateLimiter.acquire(rule, ip);
      return null;
    } catch (RateLimitedException e) {
      return LoginFailure.RATE_LIMITED;
    } catch (RuntimeException e) {
      return LoginFailure.PROVIDER_UNAVAILABLE;
    }
  }
}
