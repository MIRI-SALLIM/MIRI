package com.mirisallim.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.probe.ProbeController;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProbeController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandlerTest.FixedClock.class)
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

  @TestConfiguration(proxyBeanMethods = false)
  static class FixedClock {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    }
  }

  @Autowired MockMvc mvc;

  @Test
  void domainExceptionBecomesProblemJson() throws Exception {
    mvc.perform(get("/probe/domain"))
        .andExpect(status().isConflict())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.type").value("urn:mirisallim:problem:PROBE_CONFLICT"))
        .andExpect(jsonPath("$.code").value("PROBE_CONFLICT"))
        .andExpect(jsonPath("$.timestamp").value("2026-01-01T00:00:00Z"));
  }

  @Test
  void validationFailureReturns422WithFieldNamesButNoRejectedValues() throws Exception {
    String body =
        mvc.perform(
                post("/probe/validate")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"secret-value-xyz\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
            .andExpect(jsonPath("$.fieldErrors[0].reason").value("Size"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("secret-value-xyz");
  }

  @Test
  void malformedJsonReturns400ProblemJson() throws Exception {
    String body =
        mvc.perform(post("/probe/validate").contentType(MediaType.APPLICATION_JSON).content("{bad"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("bad");
  }

  @Test
  void unexpectedExceptionIsNotEchoedInBodyOrLogs(CapturedOutput output) throws Exception {
    String body =
        mvc.perform(get("/probe/boom"))
            .andExpect(status().isInternalServerError())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("secret-answer-42");
    assertThat(output.getAll())
        .as("the handler logs the exception class")
        .contains("java.lang.IllegalStateException")
        .doesNotContain("secret-answer-42");
  }

  @Test
  void wrongMethodReturns405WithAllowHeader() throws Exception {
    mvc.perform(post("/probe/domain"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
        .andExpect(header().string("Allow", Matchers.containsString("GET")));
  }

  @Test
  void unsupportedMediaTypeReturns415() throws Exception {
    mvc.perform(post("/probe/validate").contentType(MediaType.TEXT_PLAIN).content("name"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void missingParamReturns400() throws Exception {
    mvc.perform(get("/probe/param"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void missingHeaderReturns400() throws Exception {
    mvc.perform(get("/probe/header"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
  }

  @Test
  void pathTypeMismatchReturns400WithoutEcho() throws Exception {
    String body =
        mvc.perform(get("/probe/uuid/secret-xyz"))
            .andExpect(status().isBadRequest())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("secret-xyz");
  }
}
