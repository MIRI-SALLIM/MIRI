package com.mirisallim.identity.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.mirisallim.identity.application.AuthenticatedUser;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@JsonInclude(JsonInclude.Include.NON_NULL)
record AccountResponse(
    UUID userId, @Nullable String displayName, @Nullable String profileImageUrl) {

  static AccountResponse from(AuthenticatedUser user) {
    return new AccountResponse(user.userId(), user.displayName(), user.profileImageUrl());
  }
}
