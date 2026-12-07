package com.mirisallim.common.idempotency;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.error.DomainException;

public class IdempotencyException extends DomainException {

  IdempotencyException(CommonError error) {
    super(error);
  }
}
