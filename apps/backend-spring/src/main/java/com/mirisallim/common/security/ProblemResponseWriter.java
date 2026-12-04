package com.mirisallim.common.security;

import com.mirisallim.common.error.ErrorCode;
import com.mirisallim.common.error.ProblemFactory;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ProblemResponseWriter {

  private final JsonMapper jsonMapper;
  private final Clock clock;

  public ProblemResponseWriter(JsonMapper jsonMapper, Clock clock) {
    this.jsonMapper = jsonMapper;
    this.clock = clock;
  }

  public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
    response.setStatus(errorCode.status().value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response
        .getOutputStream()
        .write(jsonMapper.writeValueAsBytes(ProblemFactory.create(errorCode, clock.instant())));
  }
}
