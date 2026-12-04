package com.mirisallim.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.support.PostgresContainerConfig;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "mirisallim.security.allowed-origins=https://app.example")
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
class SecurityBaselineIT {

  @Autowired MockMvc mvc;

  @Test
  void healthEndpointIsOpenAndCarriesSecurityHeaders() throws Exception {
    mvc.perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(
            header()
                .string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
        .andExpect(header().string("Referrer-Policy", "no-referrer"))
        .andExpect(header().doesNotExist("Strict-Transport-Security"));

    mvc.perform(get("/actuator/health").secure(true))
        .andExpect(status().isOk())
        .andExpect(
            header()
                .string("Strict-Transport-Security", Matchers.containsString("max-age=31536000")));
  }

  @Test
  void unknownPathIsDeniedByDefaultWithProblemJson() throws Exception {
    String body =
        mvc.perform(get("/nothing-here"))
            .andExpect(status().isForbidden())
            .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("exception").doesNotContain("trace");
  }

  @Test
  void deniedResponseStillCarriesNoStore() throws Exception {
    mvc.perform(get("/nothing-here"))
        .andExpect(status().isForbidden())
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")));
  }

  @Test
  void postWithoutOriginIsRejectedBeforeRouting() throws Exception {
    mvc.perform(post("/nothing-here"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"));
  }

  @Test
  void postFromAllowedOriginToUnknownPathIsStillDenied() throws Exception {
    mvc.perform(post("/nothing-here").header("Origin", "https://app.example"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
  }
}
