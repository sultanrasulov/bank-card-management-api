package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.TestKeys;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.TokenIssuer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Every user changes their own password, given the current one, a few times per window. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R4")
@Tag("R15")
@Tag("R16")
class OwnPasswordIT {

  private static final String OWN_PASSWORD = "/api/v1/me/password";
  private static final String CURRENT = "the-password-of-a-new-user";
  private static final String NEXT = "the-next-password-of-anna";
  private static final String WRONG = "not-the-password-of-anna";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;

  private UserId admin = new UserId(UUID.randomUUID());
  private UserId anna = new UserId(UUID.randomUUID());

  @BeforeEach
  void anAdminRegistersAnna() throws Exception {
    admin = users.findByUsername(new Username(TestKeys.ADMIN_USERNAME)).orElseThrow().id();
    String body =
        json.writeValueAsString(
            json.createObjectNode()
                .put("username", "anna")
                .put("password", CURRENT)
                .put("role", "USER"));
    HttpResponse<String> registered = send(tokenOf(admin), "POST", "/api/v1/admin/users", body);
    assertThat(registered.statusCode()).isEqualTo(201);
    anna = new UserId(UUID.fromString(json.readTree(registered.body()).get("id").asString()));
  }

  // The tokens are a second older than the change, so the change revokes them, the caller's too.
  @Test
  void aChangeEndsEveryEarlierTokenAndTheNewPasswordLogsIn() throws Exception {
    String earlier = tokenOf(anna);
    String callers = tokenOf(anna);
    clock.advance(Duration.ofSeconds(1));

    HttpResponse<String> changed = change(callers, CURRENT, NEXT);

    assertThat(changed.statusCode()).isEqualTo(204);
    assertThat(changed.body()).isEmpty();
    assertProblem(change(callers, NEXT, CURRENT), 401, "auth.unauthenticated");
    assertProblem(change(earlier, NEXT, CURRENT), 401, "auth.unauthenticated");
    assertProblem(logIn("anna", CURRENT), 401, "auth.invalid_credentials");
    HttpResponse<String> loggedIn = logIn("anna", NEXT);
    assertThat(loggedIn.statusCode()).isEqualTo(200);
    String fresh = json.readTree(loggedIn.body()).get("accessToken").asString();
    // A refusal of the body, not of the token: the new token is accepted.
    assertProblem(change(fresh, WRONG, CURRENT), 400, "auth.wrong_current_password");
  }

  @Test
  void aWrongCurrentPasswordChangesNothing() throws Exception {
    clock.advance(Duration.ofSeconds(1));

    assertProblem(change(tokenOf(anna), WRONG, NEXT), 400, "auth.wrong_current_password");

    assertThat(users.findById(anna).orElseThrow().passwordChangedAt().value())
        .isEqualTo(MutableClock.START);
    assertThat(logIn("anna", CURRENT).statusCode()).isEqualTo(200);
  }

  @Test
  void anAdminChangesTheirOwnPasswordHere() throws Exception {
    String admins = tokenOf(admin);
    clock.advance(Duration.ofSeconds(1));

    assertThat(change(admins, TestKeys.adminPassword().value(), NEXT).statusCode()).isEqualTo(204);

    assertProblem(send(admins, "GET", "/api/v1/admin/users", null), 401, "auth.unauthenticated");
    assertThat(logIn(TestKeys.ADMIN_USERNAME, NEXT).statusCode()).isEqualTo(200);
  }

  // A body that breaks a rule is refused before the attempt is reserved; every reserved attempt
  // counts, a success included.
  @Test
  void theSixthAttemptIsRefusedAndAnInvalidBodyCostsNone(CapturedOutput output) throws Exception {
    String token = tokenOf(anna);
    for (int i = 0; i < 5; i++) {
      assertProblem(change(token, CURRENT, "fourteen-chars"), 400, "request.invalid");
    }
    for (int i = 0; i < 4; i++) {
      assertProblem(change(token, WRONG, NEXT), 400, "auth.wrong_current_password");
    }
    clock.advance(Duration.ofSeconds(1));
    assertThat(change(token, CURRENT, NEXT).statusCode()).isEqualTo(204);
    clock.advance(Duration.ofSeconds(1));

    HttpResponse<String> refused = change(tokenOf(anna), NEXT, CURRENT);

    assertProblem(refused, 429, "auth.too_many_attempts");
    assertThat(refused.headers().firstValue("Retry-After")).hasValue("898");
    assertThat(events(output, refused))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.at("/event/action").asString()).isEqualTo("password.change_throttled");
          assertThat(event.at("/user/id").asString()).isEqualTo(anna.value().toString());
          assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
        });
  }

  @Test
  void aChangeIsAuditedWithTheCallerAndTheAddress(CapturedOutput output) throws Exception {
    HttpResponse<String> changed = change(tokenOf(anna), CURRENT, NEXT);

    assertThat(events(output, changed))
        .singleElement()
        .satisfies(event -> {
          assertThat(event.at("/event/action").asString()).isEqualTo("password.changed");
          assertThat(event.at("/user/id").asString()).isEqualTo(anna.value().toString());
          assertThat(event.at("/user/target/id").asString()).isEqualTo(anna.value().toString());
          assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
        });
    assertThat(output.getOut()).doesNotContain(CURRENT, NEXT);
  }

  private List<JsonNode> events(CapturedOutput output, HttpResponse<String> response) {
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    return output
        .getOut()
        .lines()
        .filter(line -> line.startsWith("{"))
        .map(json::readTree)
        .filter(line -> line.at("/log/logger").asString().equals("audit"))
        .filter(line -> line.at("/http/request/id").asString().equals(requestId))
        .toList();
  }

  private void assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo(code);
  }

  private String tokenOf(UserId user) {
    return issuer.issue(user, clock.instant()).value();
  }

  private HttpResponse<String> change(String token, String current, String next)
      throws IOException, InterruptedException {
    String body =
        json.writeValueAsString(
            json.createObjectNode().put("currentPassword", current).put("newPassword", next));
    return send(token, "PUT", OWN_PASSWORD, body);
  }

  private HttpResponse<String> logIn(String username, String password)
      throws IOException, InterruptedException {
    String body =
        json.writeValueAsString(
            json.createObjectNode().put("username", username).put("password", password));
    return send(null, "POST", "/api/v1/auth/login", body);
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
