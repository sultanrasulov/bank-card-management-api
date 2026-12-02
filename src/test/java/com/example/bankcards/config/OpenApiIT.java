package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.exception.ErrorCode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The served specification and the committed docs/openapi.yaml are one document. */
@IntegrationTest
@Tag("R19")
class OpenApiIT {

  private static final Path COMMITTED = Path.of("docs/openapi.yaml");
  private static final Path GENERATED = Path.of("target/openapi.yaml");
  // Set by make openapi, which replaces the committed file instead of comparing with it.
  private static final boolean WRITE = Boolean.getBoolean("openapi.write");

  private final HttpClient client =
      HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Test
  void theCommittedSpecificationIsTheServedOne() throws Exception {
    HttpResponse<String> response = get("/v3/api-docs.yaml");
    // Neither compared nor written when it is not the specification.
    assertThat(response.statusCode()).isEqualTo(200);
    String served = lf(response.body());

    if (WRITE) {
      Files.writeString(COMMITTED, served, StandardCharsets.UTF_8);
      return;
    }
    String committed =
        Files.exists(COMMITTED) ? lf(Files.readString(COMMITTED, StandardCharsets.UTF_8)) : "";
    if (!served.equals(committed)) {
      Files.createDirectories(GENERATED.getParent());
      Files.writeString(GENERATED, served, StandardCharsets.UTF_8);
      fail(
          "docs/openapi.yaml differs from the served specification, written to %s;"
              + " run make openapi to update it",
          GENERATED);
    }
  }

  @Test
  void theSpecificationIsOpenApi31ServedFromItsOwnOrigin() throws Exception {
    JsonNode spec = specification();

    assertThat(spec.get("openapi").asString()).startsWith("3.1.");
    assertThat(spec.get("servers")).hasSize(1);
    assertThat(spec.get("servers").get(0).get("url").asString()).isEqualTo("/");
  }

  // The error page renders failures of other requests; it is no operation of the API.
  @Test
  void theErrorPageIsNotAnOperation() throws Exception {
    assertThat(specification().path("paths").has("/error")).isFalse();
  }

  @Test
  void everyOperationNeedsABearerTokenByDefault() throws Exception {
    JsonNode spec = specification();

    JsonNode scheme = spec.at("/components/securitySchemes/bearerAuth");
    assertThat(scheme.get("type").asString()).isEqualTo("http");
    assertThat(scheme.get("scheme").asString()).isEqualTo("bearer");
    assertThat(scheme.get("bearerFormat").asString()).isEqualTo("JWT");
    assertThat(spec.get("security")).hasSize(1);
    assertThat(spec.get("security").get(0).has("bearerAuth")).isTrue();
  }

  @Test
  void theProblemSchemaDescribesTheErrorDocument() throws Exception {
    JsonNode problem = specification().at("/components/schemas/Problem");

    assertThat(problem.get("properties").propertyNames())
        .containsExactlyInAnyOrder(
            "type", "title", "status", "detail", "instance", "code", "requestId", "errors");
    assertThat(problem.get("required").valueStream().map(JsonNode::asString))
        .containsExactlyInAnyOrder("type", "title", "status", "detail", "code");
    assertThat(problem.at("/properties/errors/items/properties").propertyNames())
        .containsExactlyInAnyOrder("field", "code", "detail");
  }

  // A closed enum would make a generated client fail on a code added later.
  @Test
  void theCodeOfAProblemListsTheCatalogAsAnExtensibleEnum() throws Exception {
    JsonNode code = specification().at("/components/schemas/Problem/properties/code");

    assertThat(code.has("enum")).isFalse();
    assertThat(code.get("x-extensible-enum").valueStream().map(JsonNode::asString))
        .containsExactlyElementsOf(
            Arrays.stream(ErrorCode.values()).map(ErrorCode::code).sorted().toList());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "/swagger-ui.html",
        "/swagger-ui/index.html",
        "/v3/api-docs",
        "/v3/api-docs/swagger-config",
        "/v3/api-docs.yaml"
      })
  void everyDocumentationPathAnswersWithoutAToken(String path) throws Exception {
    assertThat(get(path).statusCode()).isEqualTo(200);
  }

  @Test
  void swaggerUiOpensWithoutAToken() throws Exception {
    HttpResponse<String> response = get("/swagger-ui.html");

    assertThat(response.uri().getPath()).isEqualTo("/swagger-ui/index.html");
    assertThat(response.headers().firstValue("Content-Type"))
        .hasValueSatisfying(type -> assertThat(type).startsWith("text/html"));
    assertThat(response.body()).contains("Swagger UI");
  }

  private JsonNode specification() throws IOException, InterruptedException {
    HttpResponse<String> response = get("/v3/api-docs");
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body());
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private static String lf(String text) {
    return text.replace("\r\n", "\n");
  }
}
