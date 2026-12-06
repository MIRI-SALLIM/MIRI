package com.mirisallim.light.web;

import com.mirisallim.light.application.LightInvitationService.InvitationSnapshot;
import java.time.Instant;

public record InvitationResponse(String mode, String duration, Instant expiresAt) {

  static InvitationResponse from(InvitationSnapshot invitation) {
    return new InvitationResponse("light", "3분", invitation.expiresAt());
  }
}
