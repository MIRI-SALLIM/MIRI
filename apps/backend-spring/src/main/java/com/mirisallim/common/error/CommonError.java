package com.mirisallim.common.error;

import org.springframework.http.HttpStatus;

public enum CommonError implements ErrorCode {
  VALIDATION_FAILED(HttpStatus.UNPROCESSABLE_CONTENT, "입력값을 다시 확인해 주세요."),
  MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다."),
  ACCESS_DENIED(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
  FORBIDDEN_ORIGIN(HttpStatus.FORBIDDEN, "허용되지 않은 출처에서 온 요청입니다."),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");

  private final HttpStatus status;
  private final String title;

  CommonError(HttpStatus status, String title) {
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
