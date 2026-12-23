package com.mirisallim.openapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mirisallim.support.PostgresContainerConfig;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

// The probe controller only exists in test sources, so it must not leak into the contract.
@SpringBootTest(
    properties = {
      "springdoc.api-docs.enabled=true",
      "springdoc.packages-to-exclude=com.mirisallim.probe"
    })
@AutoConfigureMockMvc
@Import(PostgresContainerConfig.class)
class OpenApiContractIT {

  private static final Path CONTRACT = Path.of("openapi.json");

  private static final JsonMapper CONTRACT_MAPPER =
      JsonMapper.builder()
          .enable(SerializationFeature.INDENT_OUTPUT)
          .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
          .build();

  @Autowired MockMvc mvc;

  @Test
  void committedOpenApiMatchesGenerated() throws Exception {
    String generated = normalize(fetchDocs());

    if (Boolean.getBoolean("openapi.update")) {
      Files.writeString(CONTRACT, generated, StandardCharsets.UTF_8);
    }

    assertThat(CONTRACT)
        .as("run ./gradlew test -Dopenapi.update=true to create %s", CONTRACT)
        .exists();
    String committed = Files.readString(CONTRACT, StandardCharsets.UTF_8).replace("\r\n", "\n");
    assertThat(committed)
        .as("openapi.json is stale; run ./gradlew test -Dopenapi.update=true")
        .isEqualTo(generated);
  }

  @Test
  void lightResultIsOneOfDiscriminatedByStatus() throws Exception {
    JsonNode docs = CONTRACT_MAPPER.readTree(fetchDocs());
    JsonNode result = docs.at("/components/schemas/LightResultResponse");

    assertThat(
            docs.at(
                    "/paths/~1api~1v1~1light~1sessions~1{id}~1result/get/responses/200/content/*~1*"
                        + "/schema/$ref")
                .asString())
        .isEqualTo("#/components/schemas/LightResultResponse");
    assertThat(result.get("oneOf").valueStream().map(ref -> ref.get("$ref").asString()))
        .containsExactlyInAnyOrder(
            "#/components/schemas/WaitingResultResponse",
            "#/components/schemas/ReadyResultResponse");
    assertThat(result.at("/discriminator/propertyName").asString()).isEqualTo("status");
    assertThat(result.at("/discriminator/mapping/waiting").asString())
        .isEqualTo("#/components/schemas/WaitingResultResponse");
    assertThat(result.at("/discriminator/mapping/ready").asString())
        .isEqualTo("#/components/schemas/ReadyResultResponse");
  }

  @Test
  void responseFieldsAreRequiredAndNullableOnesSaySo() throws Exception {
    JsonNode schemas = CONTRACT_MAPPER.readTree(fetchDocs()).at("/components/schemas");

    assertThat(names(schemas.at("/SessionResponse/required")))
        .containsExactlyInAnyOrder(
            "id", "invitationCode", "myRole", "status", "createdAt", "expiresAt");
    assertThat(names(schemas.at("/ComparisonView/required"))).contains("myAnswer", "isHit");
    assertThat(names(schemas.at("/ComparisonView/properties/myAnswer/type")))
        .containsExactlyInAnyOrder("integer", "null");
    assertThat(names(schemas.at("/SaveInputRequest/properties/answers/items/type")))
        .containsExactlyInAnyOrder("integer", "null");
    assertThat(names(schemas.at("/InputResponse/properties/guesses/items/type")))
        .containsExactlyInAnyOrder("integer", "null");
    // The account response leaves missing values out instead of sending null.
    assertThat(names(schemas.at("/AccountResponse/required"))).containsExactly("userId");
  }

  private static List<String> names(JsonNode array) {
    return array.valueStream().map(JsonNode::asString).toList();
  }

  @Test
  void docsResponseCarriesBaselineSecurityHeaders() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(
            header()
                .string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
        .andExpect(header().string("Referrer-Policy", "no-referrer"));
  }

  private String fetchDocs() throws Exception {
    return mvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  @SuppressWarnings("unchecked")
  private static String normalize(String json) {
    Map<String, Object> document = CONTRACT_MAPPER.readValue(json, Map.class);
    document.remove("servers");
    // The pretty printer uses the platform line separator; the committed file is always LF.
    return CONTRACT_MAPPER.writeValueAsString(document).replace("\r\n", "\n") + "\n";
  }
}
