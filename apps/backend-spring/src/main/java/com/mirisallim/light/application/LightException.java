package com.mirisallim.light.application;

import com.mirisallim.common.error.DomainException;
import com.mirisallim.common.error.ErrorCode;

public class LightException extends DomainException {

  public LightException(ErrorCode errorCode) {
    super(errorCode);
  }
}
