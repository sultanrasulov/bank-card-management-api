package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Everything but the public paths is denied, and every refusal is problem+json. */
@IntegrationTest
@Tag("R15")
class SecurityIT {

  private final HttpClient client = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Autowired private ApplicationContext context;

  @Test
  void aPathOutsideThePublicOnesNeedsABearerToken() throws Exception {
    HttpResponse<String> response = send("GET", "/api/v1/me/cards");

    JsonNode problem = problem(response, 401, "auth.unauthenticated");
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
    assertThat(problem.get("instance").asString()).isEqualTo("/api/v1/me/cards");
    assertThat(problem.get("requestId").asString())
        .isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
  }

  @ParameterizedTest
  @CsvSource({
    "POST, /logout",
    "GET, /logout",
    "GET, /login",
    "POST, /actuator/health",
    "GET, /actuator"
  })
  void noOtherPathIsOpen(String method, String path) throws Exception {
    problem(send(method, path), 401, "auth.unauthenticated");
  }

  @Test
  void aPathWithAnEncodedLineBreakIsMalformed() throws Exception {
    problem(send("GET", "/api/v1/me/cards%0aforged"), 400, "request.malformed");
  }

  @Test
  void healthAnswersWithoutATokenAndShowsOnlyItsStatus() throws Exception {
    HttpResponse<String> response = send("GET", "/actuator/health");

    assertThat(response.statusCode()).isEqualTo(200);
    JsonNode health = json.readTree(response.body());
    assertThat(health.propertyNames()).containsExactly("status");
    assertThat(health.get("status").asString()).isEqualTo("UP");
  }

  // Until springdoc serves them, a documentation path answers 404; what matters here is that
  // the chain lets it through.
  @ParameterizedTest
  @ValueSource(
      strings = {
        "/swagger-ui.html",
        "/swagger-ui/index.html",
        "/v3/api-docs",
        "/v3/api-docs/swagger-config",
        "/v3/api-docs.yaml"
      })
  void theDocumentationPathsAreNotRefused(String path) throws Exception {
    assertThat(send("GET", path).statusCode()).isNotEqualTo(401).isNotEqualTo(403);
  }

  // A refusal written before the chain runs, the size filter's 413 or the firewall's 400, carries
  // none of them: the filter that writes them has not run.
  @ParameterizedTest
  @ValueSource(strings = {"/actuator/health", "/api/v1/me/cards"})
  void aResponseOfTheChainCarriesTheSecurityHeadersAndNoSession(String path) throws Exception {
    HttpHeaders headers = send("GET", path).headers();

    assertThat(headers.firstValue("Cache-Control"))
        .hasValue("no-cache, no-store, max-age=0, must-revalidate");
    assertThat(headers.firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(headers.firstValue("X-Frame-Options")).hasValue("DENY");
    assertThat(headers.firstValue("Content-Security-Policy")).hasValue("frame-ancestors 'none'");
    assertThat(headers.firstValue("Referrer-Policy")).hasValue("no-referrer");
    // Sent only over TLS, which this test does not use.
    assertThat(headers.firstValue("Strict-Transport-Security")).isEmpty();
    assertThat(headers.firstValue("Set-Cookie")).isEmpty();
  }

  // The generated user is the only source of the "Using generated security password" line.
  @Test
  void noUserIsGeneratedSoNoPasswordIsLogged() {
    assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();
  }

  private JsonNode problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("status").asInt()).isEqualTo(status);
    assertThat(problem.get("code").asString()).isEqualTo(code);
    return problem;
  }

  private HttpResponse<String> send(String method, String path)
      throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody())
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
