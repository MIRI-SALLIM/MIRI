package com.mirisallim.probe;

import com.mirisallim.common.error.DomainException;
import com.mirisallim.common.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProbeController {

  record ProbeCode(String code, HttpStatus status, String title) implements ErrorCode {}

  static final class ProbeException extends DomainException {
    ProbeException() {
      super(new ProbeCode("PROBE_CONFLICT", HttpStatus.CONFLICT, "프로브 충돌"));
    }
  }

  record ProbeRequest(@NotBlank @Size(max = 3) String name) {}

  @GetMapping("/probe/domain")
  void domain() {
    throw new ProbeException();
  }

  @PostMapping("/probe/validate")
  void validate(@Valid @RequestBody ProbeRequest request) {}

  @GetMapping("/probe/param")
  void param(@RequestParam String q) {}

  @GetMapping("/probe/header")
  void header(@RequestHeader("X-Probe") String h) {}

  @GetMapping("/probe/uuid/{id}")
  void uuid(@PathVariable UUID id) {}

  @GetMapping("/probe/boom")
  void boom() {
    throw new IllegalStateException("secret-answer-42");
  }
}
