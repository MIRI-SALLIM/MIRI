package com.mirisallim.common.error;

import org.springframework.http.HttpStatus;

public interface ErrorCode {

  String code();

  HttpStatus status();

  String title();
}
