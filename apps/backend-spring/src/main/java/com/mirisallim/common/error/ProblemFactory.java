package com.mirisallim.common.error;

import java.net.URI;
import java.time.Instant;
import org.springframework.http.ProblemDetail;

public final class ProblemFactory {

  private ProblemFactory() {}

  public static ProblemDetail create(ErrorCode errorCode, Instant now) {
    ProblemDetail problem = ProblemDetail.forStatus(errorCode.status());
    problem.setType(URI.create("urn:mirisallim:problem:" + errorCode.code()));
    problem.setTitle(errorCode.title());
    problem.setProperty("code", errorCode.code());
    problem.setProperty("timestamp", now.toString());
    return problem;
  }
}
