package com.mirisallim.light.application;

import com.mirisallim.light.domain.Role;
import java.util.UUID;

public record AuthenticatedParticipant(UUID participantId, UUID sessionId, Role role) {}
