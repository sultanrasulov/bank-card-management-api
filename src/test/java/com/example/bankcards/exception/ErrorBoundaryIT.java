package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.FailingFilter;
import com.example.bankcards.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Errors raised outside Spring MVC leave as the same problem+json as every other error. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R15")
class ErrorBoundaryIT {

  private final HttpClient client = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Test
  void aFailingFilterGivesAnInternalProblemThatSharesItsRequestIdWithTheLog(CapturedOutput output)
      throws Exception {
    HttpResponse<String> response = get(FailingFilter.THROWS);

    assertThat(response.statusCode()).isEqualTo(500);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.propertyNames())
        .containsExactly("type", "title", "status", "detail", "instance", "code", "requestId");
    assertThat(problem.get("type").asString()).isEqualTo("about:blank");
    assertThat(problem.get("title").asString()).isEqualTo("Internal Server Error");
    assertThat(problem.get("status").asInt()).isEqualTo(500);
    assertThat(problem.get("instance").asString()).isEqualTo(FailingFilter.THROWS);
    assertThat(problem.get("code").asString()).isEqualTo("internal");
    String requestId = problem.get("requestId").asString();
    assertThat(response.headers().firstValue("X-Request-Id")).hasValue(requestId);
    assertThat(response.body()).doesNotContain(FailingFilter.SECRET).doesNotContain("Exception");
    // Logged once, at the error boundary, with the request's id: not again by the container.
    assertThat(output.getOut().lines().filter(line -> line.contains(FailingFilter.SECRET)))
        .singleElement()
        .asString()
        .contains(requestId)
        .contains("\"level\":\"ERROR\"");
    assertThat(output.getOut().lines().filter(line -> line.contains(requestId)))
        .anyMatch(line -> line.contains("GET " + FailingFilter.THROWS + " 500 "));
  }

  @Test
  void anErrorSentWithA4xxStatusGetsTheCodeOfThatStatus() throws Exception {
    HttpResponse<String> response = get(FailingFilter.SENDS_400);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo("request.malformed");
    assertThat(problem.get("requestId").asString())
        .isEqualTo(response.headers().firstValue("X-Request-Id").orElseThrow());
    assertThat(response.body()).doesNotContain(FailingFilter.SECRET);
  }

  @Test
  void noErrorDocumentHoldsANullMember() throws Exception {
    for (String path : new String[] {FailingFilter.THROWS, FailingFilter.SENDS_400}) {
      JsonNode problem = json.readTree(get(path).body());

      assertThat(problem.properties())
          .allSatisfy(
              member -> assertThat(member.getValue().isNull()).as(member.getKey()).isFalse());
      assertThat(problem.has("errors")).isFalse();
    }
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
