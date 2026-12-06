package com.mirisallim.light.web;

import com.mirisallim.common.ratelimit.RateLimiter;
import com.mirisallim.common.security.ClientIpResolver;
import com.mirisallim.light.application.AuthenticatedParticipant;
import com.mirisallim.light.application.LightInvitationService;
import com.mirisallim.light.application.LightProperties;
import com.mirisallim.light.application.LightSessionService.IssuedSession;
import com.mirisallim.light.domain.InviteCodes;
import com.mirisallim.light.web.security.ParticipantCookies;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/light/invitations")
class LightInvitationController {

  private final LightInvitationService invitations;
  private final ParticipantCookies cookies;
  private final RateLimiter rateLimiter;
  private final ClientIpResolver clientIps;
  private final LightProperties properties;

  LightInvitationController(
      LightInvitationService invitations,
      ParticipantCookies cookies,
      RateLimiter rateLimiter,
      ClientIpResolver clientIps,
      LightProperties properties) {
    this.invitations = invitations;
    this.cookies = cookies;
    this.rateLimiter = rateLimiter;
    this.clientIps = clientIps;
    this.properties = properties;
  }

  @GetMapping("/{code}")
  InvitationResponse lookup(@PathVariable String code, HttpServletRequest request) {
    limitAttempts(code, request);
    return InvitationResponse.from(invitations.lookup(code));
  }

  @PostMapping("/{code}/join")
  SessionResponse join(
      @PathVariable String code,
      @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
      @AuthenticationPrincipal @Parameter(hidden = true) AuthenticatedParticipant participant,
      HttpServletRequest request,
      HttpServletResponse response) {
    limitAttempts(code, request);
    IssuedSession issued = invitations.join(code, idempotencyKey, Optional.ofNullable(participant));
    if (issued.token() != null) {
      response.addHeader(
          HttpHeaders.SET_COOKIE,
          cookies.issue(issued.token(), issued.session().expiresAt()).toString());
    }
    return SessionResponse.from(issued.session());
  }

  // Counted before the service runs, outside any transaction, so a 404 still uses up an attempt.
  // The per-code bucket uses the normalized code so prefix and case variants share one bucket.
  private void limitAttempts(String code, HttpServletRequest request) {
    String ip = clientIps.resolve(request);
    rateLimiter.acquire(properties.invitePerIp(), ip);
    rateLimiter.acquire(
        properties.invitePerCode(), ip + "|" + InviteCodes.normalize(code).orElse(code));
  }
}
