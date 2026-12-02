package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class RequestIdIT {

  private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Test
  void theResponseAndOneLogLineShareTheRequestId(CapturedOutput output) throws Exception {
    HttpResponse<String> response = get("/nothing/here");

    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    assertThat(requestId).matches(UUID);
    assertThat(output.getOut().lines().filter(line -> line.contains(requestId)))
        .singleElement()
        .asString()
        .contains("GET /nothing/here ")
        .contains("\"client\":{\"address\":\"127.0.0.1\"}");
  }

  @Test
  void aForwardedHeaderDoesNotChangeTheClientAddress(CapturedOutput output) throws Exception {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/nothing/here"))
                .header("X-Forwarded-For", "203.0.113.9")
                .build(),
            HttpResponse.BodyHandlers.ofString());

    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    assertThat(output.getOut().lines().filter(line -> line.contains(requestId)))
        .singleElement()
        .asString()
        .contains("\"client\":{\"address\":\"127.0.0.1\"}")
        .doesNotContain("203.0.113.9");
  }

  @Test
  void aHealthCheckWritesNoLine(CapturedOutput output) throws Exception {
    HttpResponse<String> response = get("/actuator/health");

    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    assertThat(output.getOut()).doesNotContain(requestId);
  }

  // A refusal is an expected answer, logged at DEBUG: the request's own line is its only one.
  @Test
  void aRefusalKeepsTheRequestIdAndAddsNoSecondLine(CapturedOutput output) throws Exception {
    HttpResponse<String> response = get("/nothing/here?number=4000001234567899");

    assertThat(response.statusCode()).isEqualTo(401);
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    assertThat(output.getOut().lines().filter(line -> line.contains(requestId)))
        .singleElement()
        .asString()
        .contains("GET /nothing/here 401 ");
    assertThat(output.getOut()).doesNotContain("4000001234567899");
  }

  @Test
  void anEncodedLineBreakInThePathLeavesOneLine(CapturedOutput output) throws Exception {
    get("/a%0aforged-line");

    assertThat(output.getOut().lines().filter(line -> line.contains("forged-line"))).hasSize(1);
  }

  @Test
  void anIncomingRequestIdWithALineBreakReachesNeitherTheResponseNorTheLog(CapturedOutput output)
      throws Exception {
    String response = raw("X-Request-Id: client-chosen\nforged-header: injected");

    assertThat(response).doesNotContain("client-chosen").doesNotContain("injected");
    assertThat(output.getOut()).doesNotContain("client-chosen").doesNotContain("injected");
  }

  @Test
  void aLongIncomingRequestIdReachesNeitherTheResponseNorTheLog(CapturedOutput output)
      throws Exception {
    String longId = "x".repeat(10 * 1024);

    String response = raw("X-Request-Id: " + longId);

    assertThat(response).doesNotContain(longId.substring(0, 64));
    assertThat(output.getOut()).doesNotContain(longId.substring(0, 64));
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return client.send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  // The JDK's client refuses to send a line break in a header, as any client should; a hostile one
  // writes the bytes itself.
  private String raw(String header) throws IOException {
    try (Socket socket = new Socket("localhost", port)) {
      OutputStream out = socket.getOutputStream();
      out.write(
          ("GET /actuator/health HTTP/1.1\r\nHost: localhost\r\n"
                  + header
                  + "\r\nConnection: close\r\n\r\n")
              .getBytes(StandardCharsets.ISO_8859_1));
      out.flush();
      InputStream in = socket.getInputStream();
      return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
    }
  }
}
