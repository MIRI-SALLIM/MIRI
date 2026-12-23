package com.mirisallim.identity.application;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record AuthenticatedUser(
    UUID userId, @Nullable String displayName, @Nullable String profileImageUrl) {}
