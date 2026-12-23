package com.mirisallim.identity.application;

import org.jspecify.annotations.Nullable;

public record KakaoProfile(
    String providerUserId, @Nullable String displayName, @Nullable String profileImageUrl) {}
