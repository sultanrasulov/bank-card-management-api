package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A request body is read no further than its limit, whoever reads it. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R15")
class RequestSizeIT {

  private static final int LIMIT = 16 * 1024;
  private static final String PATH = "/api/v1/me/transfers";

  private final HttpClient client = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Autowired private ServletWebServerApplicationContext context;

  @Test
  void aBodyAboveTheLimitIsTooLargeBeforeTheCallerIsAuthenticated() throws Exception {
    HttpResponse<String> response = post(LIMIT + 1);

    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo("request.too_large");
    assertThat(problem.get("instance").asString()).isEqualTo(PATH);
    assertThat(problem.get("requestId").asString())
        .isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
  }

  // It passes the size check and meets the next one: the caller has no token.
  @Test
  void aBodyOfExactlyTheLimitPasses() throws Exception {
    assertThat(post(LIMIT).statusCode()).isEqualTo(401);
  }

  // Spring's FormContentFilter reads a form sent by PUT before the security chain, so this body
  // meets the limit outside Spring MVC, where no advice answers it.
  @Test
  void aChunkedBodyReadBeforeSpringMvcIsTooLarge(CapturedOutput output) throws Exception {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + PATH))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .PUT(
                    HttpRequest.BodyPublishers.ofInputStream(
                        () -> new ByteArrayInputStream(new byte[LIMIT + 1])))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("request.too_large");
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    assertThat(output.getOut().lines().filter(line -> line.contains(requestId)))
        .singleElement()
        .asString()
        .contains("PUT " + PATH + " 413 ");
  }

  // The API takes no upload. With multipart on, the container would parse this body through its
  // own stream, past the limit, on every path that reaches Spring MVC, health included, and
  // answer a part above its own limit of 1 MB with 413.
  @Test
  void aMultipartBodyIsNotParsed() throws Exception {
    byte[] body =
        ("--part\r\nContent-Disposition: form-data; name=\"file\"; filename=\"file\"\r\n\r\n"
                + "x".repeat(1024 * 1024 + 1)
                + "\r\n--part--\r\n")
            .getBytes(StandardCharsets.US_ASCII);
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
                .header("Content-Type", "multipart/form-data; boundary=part")
                .method(
                    "GET",
                    HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)))
                .build(),
            HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(200);
  }

  // Nothing in this phase asks for a parameter of a posted form, so the container's limit is read
  // where it applies.
  @Test
  void theContainerParsesAPostedFormOfAtMostTheLimit() {
    TomcatWebServer server = (TomcatWebServer) context.getWebServer();

    assertThat(Objects.requireNonNull(server).getTomcat().getConnector().getMaxPostSize())
        .isEqualTo(LIMIT);
  }

  private HttpResponse<String> post(int length) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + PATH))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(new byte[length]))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
