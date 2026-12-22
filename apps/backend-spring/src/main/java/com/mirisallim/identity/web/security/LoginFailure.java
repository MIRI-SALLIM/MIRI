package com.mirisallim.identity.web.security;

// The codes the login page receives in its error parameter.
enum LoginFailure {
  LOGIN_CANCELLED,
  LOGIN_RESTART_REQUIRED,
  PROVIDER_UNAVAILABLE,
  RATE_LIMITED
}
