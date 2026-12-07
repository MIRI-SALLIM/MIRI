package com.mirisallim.common.ratelimit;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.error.DomainException;

public class RateLimitedException extends DomainException {

  public RateLimitedException() {
    super(CommonError.RATE_LIMITED);
  }
}
