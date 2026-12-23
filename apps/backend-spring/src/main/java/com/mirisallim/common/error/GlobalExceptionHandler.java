package com.mirisallim.common.error;

import java.time.Clock;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private final Clock clock;

  public GlobalExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  record FieldViolation(String field, String reason) {}

  @ExceptionHandler(DomainException.class)
  ResponseEntity<ProblemDetail> handleDomain(DomainException ex) {
    return ResponseEntity.status(ex.errorCode().status())
        .headers(ex.headers())
        .body(problem(ex.errorCode()));
  }

  // Spring reports bean validation failures as 400; this API reports them as 422.
  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldViolation> violations =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> new FieldViolation(error.getField(), error.getCode()))
            .toList();
    ProblemDetail problem = problem(CommonError.VALIDATION_FAILED);
    problem.setProperty("fieldErrors", violations);
    return ResponseEntity.status(problem.getStatus()).headers(headers).body(problem);
  }

  // Spring's own body can echo request values (a rejected path variable, for example), so only
  // the status and headers such as Allow are kept.
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex,
      @Nullable Object body,
      HttpHeaders headers,
      HttpStatusCode statusCode,
      WebRequest request) {
    ErrorCode errorCode = errorFor(statusCode);
    if (errorCode == CommonError.INTERNAL_ERROR) {
      logUnexpected(ex);
    }
    ProblemDetail problem = problem(errorCode);
    return ResponseEntity.status(problem.getStatus()).headers(headers).body(problem);
  }

  @ExceptionHandler(Exception.class)
  ProblemDetail handleUnexpected(Exception ex) {
    logUnexpected(ex);
    return problem(CommonError.INTERNAL_ERROR);
  }

  private static ErrorCode errorFor(HttpStatusCode status) {
    return switch (status.value()) {
      case 400 -> CommonError.MALFORMED_REQUEST;
      case 404 -> CommonError.NOT_FOUND;
      case 405 -> CommonError.METHOD_NOT_ALLOWED;
      case 406 -> CommonError.NOT_ACCEPTABLE;
      case 415 -> CommonError.UNSUPPORTED_MEDIA_TYPE;
      case 422 -> CommonError.VALIDATION_FAILED;
      default ->
          status.is4xxClientError() ? CommonError.MALFORMED_REQUEST : CommonError.INTERNAL_ERROR;
    };
  }

  // Exception messages can carry user input (for example a PostgreSQL key value), so only class
  // names are logged.
  private static void logUnexpected(Exception ex) {
    Throwable cause = ex.getCause();
    log.error(
        "Unhandled exception {} caused by {}",
        ex.getClass().getName(),
        cause == null ? "none" : cause.getClass().getName());
  }

  private ProblemDetail problem(ErrorCode errorCode) {
    return ProblemFactory.create(errorCode, clock.instant());
  }
}
