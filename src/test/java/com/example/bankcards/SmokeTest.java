package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A black-box client of the composed stack, as a reviewer starts it: the image, Compose and the
 * service work together. It asserts what the README's walkthrough only prints. make smoke starts
 * the stack first; the ordinary build excludes the tag.
 */
@Tag("smoke")
@Tag("R21")
class SmokeTest {

  private static final String BASE_URL =
      "http://localhost:" + Objects.requireNonNullElse(System.getenv("APP_PORT"), "8080");

  private final HttpClient client =
      HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build();
  private final JsonMapper json = JsonMapper.builder().build();

  @Test
  void healthIsUpAndShowsOnlyItsStatus() throws Exception {
    HttpResponse<String> response = get("/actuator/health");

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode health = json.readTree(response.body());
    assertThat(health.propertyNames()).containsExactly("status");
    assertThat(health.get("status").asString()).isEqualTo("UP");
  }

  @Test
  void aPathWithoutATokenIsRefusedAsProblemJson() throws Exception {
    HttpResponse<String> response = get("/api/v1/me/cards");

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo("auth.unauthenticated");
    assertThat(problem.get("requestId").asString())
        .isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
  }

  @Test
  void swaggerUiOpensWithoutAToken() throws Exception {
    HttpResponse<String> response = get("/swagger-ui.html");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body()).contains("Swagger UI");
  }

  // The image serves the committed specification, so the one in the repository is what runs.
  @Test
  void theImageServesTheCommittedSpecification() throws Exception {
    HttpResponse<String> response = get("/v3/api-docs.yaml");

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.body().replace("\r\n", "\n"))
        .isEqualTo(
            Files.readString(Path.of("docs/openapi.yaml"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n"));
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create(BASE_URL + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
