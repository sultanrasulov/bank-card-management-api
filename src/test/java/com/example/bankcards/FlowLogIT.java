package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The flow of the README's walkthrough, run against the service with its log captured: whatever the
 * flow sends or receives, no password and no token reaches the log.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R16")
class FlowLogIT {

  private static final String FIRST = "anna-first-password";
  private static final String SECOND = "anna-second-password";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();
  private final List<String> secrets = new ArrayList<>(List.of(FIRST, SECOND));

  @LocalServerPort private int port;

  @Autowired private MutableClock clock;

  @Test
  void theWalkthroughLeavesNoPasswordAndNoTokenInTheLog(CapturedOutput output) throws Exception {
    String admin = logIn(TestKeys.ADMIN_USERNAME, TestKeys.adminPassword().value());
    assertThat(
            send(
                    admin,
                    "POST",
                    "/api/v1/admin/users",
                    body("username", "anna", "password", FIRST, "role", "USER"))
                .statusCode())
        .isEqualTo(201);
    String anna = logIn("anna", FIRST);
    assertThat(send(anna, "GET", "/api/v1/admin/users", null).statusCode()).isEqualTo(403);
    // A second later, so the change revokes the token, which a refusal then shows.
    clock.advance(Duration.ofSeconds(1));
    assertThat(
            send(
                    anna,
                    "PUT",
                    "/api/v1/me/password",
                    body("currentPassword", FIRST, "newPassword", SECOND))
                .statusCode())
        .isEqualTo(204);
    assertThat(send(anna, "PUT", "/api/v1/me/password", body()).statusCode()).isEqualTo(401);
    assertThat(
            send(null, "POST", "/api/v1/auth/login", body("username", "anna", "password", FIRST))
                .statusCode())
        .isEqualTo(401);
    logIn("anna", SECOND);

    secrets.add(TestKeys.adminPassword().value());
    assertThat(output.getOut()).doesNotContain(secrets).doesNotContain("Bearer ");
    assertThat(output.getErr()).doesNotContain(secrets).doesNotContain("Bearer ");
  }

  private String logIn(String username, String password) throws Exception {
    HttpResponse<String> response =
        send(null, "POST", "/api/v1/auth/login", body("username", username, "password", password));
    assertThat(response.statusCode()).isEqualTo(200);
    String token = json.readTree(response.body()).get("accessToken").asString();
    secrets.add(token);
    return token;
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
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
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
}
