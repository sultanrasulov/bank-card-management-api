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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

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

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String FIRST = "smoke-first-password";
  private static final String SECOND = "smoke-second-password";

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

  // The stack runs with the development values of .env.example, the first admin's included. A
  // username of its own, so the walkthrough's cardholder never collides with it.
  @Test
  void aCardholderIsKeptFromTheAdminsPathsAndChangesTheirOwnPassword() throws Exception {
    Map<String, String> values = developmentValues();
    String admin = logIn(values.get("ADMIN_USERNAME"), values.get("ADMIN_PASSWORD"));
    String username = "smoke." + UUID.randomUUID().toString().substring(0, 8);
    HttpResponse<String> registered =
        send(
            admin,
            "POST",
            "/api/v1/admin/users",
            body("username", username, "password", FIRST, "role", "USER"));
    assertThat(registered.statusCode()).isEqualTo(201);
    String cardholder = logIn(username, FIRST);

    assertProblem(send(cardholder, "GET", "/api/v1/admin/users", null), 403, "auth.forbidden");

    HttpResponse<String> changed =
        send(
            cardholder,
            "PUT",
            "/api/v1/me/password",
            body("currentPassword", FIRST, "newPassword", SECOND));
    assertThat(changed.statusCode()).isEqualTo(204);
    assertProblem(
        send(cardholder, "GET", "/api/v1/admin/users", null), 401, "auth.unauthenticated");
    assertProblem(
        send(null, "POST", LOGIN, body("username", username, "password", FIRST)),
        401,
        "auth.invalid_credentials");
    logIn(username, SECOND);
  }

  private String logIn(@Nullable String username, @Nullable String password) throws Exception {
    HttpResponse<String> response =
        send(
            null,
            "POST",
            LOGIN,
            body(
                "username",
                Objects.requireNonNull(username),
                "password",
                Objects.requireNonNull(password)));
    assertThat(response.statusCode()).isEqualTo(200);
    return json.readTree(response.body()).get("accessToken").asString();
  }

  private void assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo(code);
  }

  private String body(String... pairs) {
    ObjectNode body = json.createObjectNode();
    for (int i = 0; i < pairs.length; i += 2) {
      body.put(pairs[i], pairs[i + 1]);
    }
    return json.writeValueAsString(body);
  }

  private HttpResponse<String> send(
      @Nullable String token, String method, String path, @Nullable String body)
      throws IOException, InterruptedException {
    HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BASE_URL + path));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    if (body == null) {
      request.method(method, HttpRequest.BodyPublishers.noBody());
    } else {
      request
          .header("Content-Type", "application/json")
          .method(method, HttpRequest.BodyPublishers.ofString(body));
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  // Each NAME=value line, as Compose reads the file.
  private static Map<String, String> developmentValues() throws IOException {
    List<String> lines = Files.readAllLines(Path.of(".env.example"), StandardCharsets.UTF_8);
    return lines.stream()
        .filter(line -> !line.isBlank() && !line.startsWith("#"))
        .map(line -> line.split("=", 2))
        .collect(Collectors.toMap(pair -> pair[0], pair -> pair[1]));
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create(BASE_URL + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
