package com.mirisallim.common.ratelimit;

import com.mirisallim.common.error.CommonError;
import com.mirisallim.common.error.DomainException;
import java.time.Duration;
import org.springframework.http.HttpHeaders;

public class RateLimitedException extends DomainException {

  private final Duration retryAfter;

  public RateLimitedException(Duration retryAfter) {
    super(CommonError.RATE_LIMITED);
    this.retryAfter = retryAfter;
  }

  // Rounded up, so a client that waits this long always lands in the next window.
  @Override
  public HttpHeaders headers() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter.plusMillis(999).toSeconds()));
    return headers;
  }
}
