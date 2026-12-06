package com.mirisallim.light.web;

import com.mirisallim.common.ratelimit.RateLimiter;
import com.mirisallim.common.security.ClientIpResolver;
import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightProperties;
import com.mirisallim.light.application.LightSessionService;
import com.mirisallim.light.application.LightSessionService.IssuedSession;
import com.mirisallim.light.web.security.ParticipantCookies;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light")
class LightSessionController {

  private final LightSessionService sessions;
  private final ParticipantCookies cookies;
  private final RateLimiter rateLimiter;
  private final ClientIpResolver clientIps;
  private final LightProperties properties;

  LightSessionController(
      LightSessionService sessions,
      ParticipantCookies cookies,
      RateLimiter rateLimiter,
      ClientIpResolver clientIps,
      LightProperties properties) {
    this.sessions = sessions;
    this.cookies = cookies;
    this.rateLimiter = rateLimiter;
    this.clientIps = clientIps;
    this.properties = properties;
  }

  // The header is optional to Spring so a missing key reaches the service and answers
  // IDEMPOTENCY_KEY_REQUIRED instead of a generic 400; the contract still marks it required.
  @PostMapping("/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  SessionResponse create(
      @Parameter(required = true) @RequestHeader(name = "Idempotency-Key", required = false)
          String idempotencyKey,
      HttpServletRequest request,
      HttpServletResponse response) {
    rateLimiter.acquire(properties.create(), clientIps.resolve(request));
    IssuedSession issued = sessions.create(idempotencyKey);
    response.addHeader(
        HttpHeaders.SET_COOKIE,
        cookies.issue(issued.token(), issued.session().expiresAt()).toString());
    return SessionResponse.from(issued.session());
  }

  @GetMapping("/me/session")
  SessionResponse current(
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant) {
    return SessionResponse.from(sessions.current(participant));
  }
}
