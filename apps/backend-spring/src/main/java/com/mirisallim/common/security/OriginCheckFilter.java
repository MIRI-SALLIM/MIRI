package com.mirisallim.common.security;

import com.mirisallim.common.error.CommonError;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

public class OriginCheckFilter extends OncePerRequestFilter {

  private static final Set<String> UNSAFE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

  private final Set<String> allowedOrigins;
  private final ProblemResponseWriter writer;

  public OriginCheckFilter(Set<String> allowedOrigins, ProblemResponseWriter writer) {
    this.allowedOrigins = allowedOrigins;
    this.writer = writer;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (UNSAFE_METHODS.contains(request.getMethod())) {
      String origin = request.getHeader(HttpHeaders.ORIGIN);
      if (origin == null || !allowedOrigins.contains(origin)) {
        writer.write(response, CommonError.FORBIDDEN_ORIGIN);
        return;
      }
    }
    chain.doFilter(request, response);
  }
}
