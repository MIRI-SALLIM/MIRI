package com.mirisallim.identity.application;

import com.mirisallim.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum IdentityError implements ErrorCode {
  AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");

  private final HttpStatus status;
  private final String title;

  IdentityError(HttpStatus status, String title) {
    this.status = status;
    this.title = title;
  }

  @Override
  public String code() {
    return name();
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String title() {
    return title;
  }
}
