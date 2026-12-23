package com.mirisallim.common.error;

import org.springframework.http.HttpHeaders;

public abstract class DomainException extends RuntimeException {

  private final ErrorCode errorCode;

  protected DomainException(ErrorCode errorCode) {
    this.errorCode = errorCode;
  }

  public ErrorCode errorCode() {
    return errorCode;
  }

  public HttpHeaders headers() {
    return HttpHeaders.EMPTY;
  }

  @Override
  public final String getMessage() {
    return errorCode.code();
  }
}
