package com.mirisallim.common.error;

import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private final Clock clock;

  public GlobalExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  record FieldViolation(String field, String reason) {}

  @ExceptionHandler(DomainException.class)
  ProblemDetail handleDomain(DomainException ex) {
    return problem(ex.errorCode());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
    List<FieldViolation> violations =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> new FieldViolation(error.getField(), error.getCode()))
            .toList();
    ProblemDetail problem = problem(CommonError.VALIDATION_FAILED);
    problem.setProperty("fieldErrors", violations);
    return problem;
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ProblemDetail handleMalformed() {
    return problem(CommonError.MALFORMED_REQUEST);
  }

  @ExceptionHandler(NoResourceFoundException.class)
  ProblemDetail handleNotFound() {
    return problem(CommonError.NOT_FOUND);
  }

  // Exception messages can carry user input (for example a PostgreSQL key value), so only class
  // names are logged.
  @ExceptionHandler(Exception.class)
  ProblemDetail handleUnexpected(Exception ex) {
    Throwable cause = ex.getCause();
    log.error(
        "Unhandled exception {} caused by {}",
        ex.getClass().getName(),
        cause == null ? "none" : cause.getClass().getName());
    return problem(CommonError.INTERNAL_ERROR);
  }

  private ProblemDetail problem(ErrorCode errorCode) {
    return ProblemFactory.create(errorCode, clock.instant());
  }
}
