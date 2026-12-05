package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.repository.UserRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * A user logs in with a username and a password and receives a token for the next requests; every
 * failure is one answer, and each attempt is audited.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R4")
@Tag("R15")
@Tag("R16")
class LoginIT {

  private static final Password PASSWORD = new Password("the-password-of-the-user");
  private static final String LOGIN = "/api/v1/auth/login";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private PasswordEncoder encoder;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;

  @BeforeEach
  void startAfterTheUsersRegister() {
    clock.set(Builders.NOW.plusSeconds(60));
  }

  @Test
  void aValidLoginGivesATokenThatTheNextRequestPassesWith(CapturedOutput output) throws Exception {
    User user = users.save(Builders.aUser().password(PASSWORD, encoder).build());

    HttpResponse<String> response = logIn(user.username().value(), PASSWORD.value(), null);

    assertThat(response.statusCode()).isEqualTo(200);
    assertThat(response.headers().firstValue("Cache-Control"))
        .hasValueSatisfying(value -> assertThat(value).contains("no-store"));
    JsonNode token = json.readTree(response.body());
    assertThat(token.get("tokenType").asString()).isEqualTo("Bearer");
    assertThat(token.get("expiresIn").asLong()).isEqualTo(1800);
    String accessToken = token.get("accessToken").asString();
    assertThat(get("/api/v1/me/nothing", accessToken).statusCode()).isEqualTo(404);
    JsonNode event = auditEvent(output, response, "login.succeeded");
    assertThat(event.at("/user/id").asString()).isEqualTo(user.id().value().toString());
    assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
    assertThat(output.getOut()).doesNotContain(PASSWORD.value()).doesNotContain(accessToken);
  }

  @Test
  void aUsernameIsReadWhateverItsCase() throws Exception {
    users.save(
        Builders.aUser().username("admin").role(Role.ADMIN).password(PASSWORD, encoder).build());

    HttpResponse<String> response = logIn("Admin", PASSWORD.value(), null);

    assertThat(response.statusCode()).isEqualTo(200);
    String accessToken = json.readTree(response.body()).get("accessToken").asString();
    assertThat(get("/api/v1/admin/nothing", accessToken).statusCode()).isEqualTo(404);
  }

  @Test
  void anUnknownUserAWrongPasswordAndASuspendedUserGetOneAnswer(CapturedOutput output)
      throws Exception {
    User known = users.save(Builders.aUser().password(PASSWORD, encoder).build());
    User suspended = Builders.aUser().password(PASSWORD, encoder).build();
    suspended.suspend();
    users.save(suspended);
    String wrong = "a-wrong-password-for-anyone";

    HttpResponse<String> unknown = logIn("nobody-has-this-name", wrong, null);
    HttpResponse<String> wrongPassword = logIn(known.username().value(), wrong, null);
    HttpResponse<String> ofSuspended = logIn(suspended.username().value(), PASSWORD.value(), null);

    assertThat(json.readTree(unknown.body()).get("code").asString())
        .isEqualTo("auth.invalid_credentials");
    for (HttpResponse<String> response : List.of(unknown, wrongPassword, ofSuspended)) {
      assertThat(response.statusCode()).isEqualTo(401);
      assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
      assertThat(withoutRequestId(response)).isEqualTo(withoutRequestId(unknown));
    }
    assertThat(auditEvent(output, unknown, "login.failed").at("/user/id").isMissingNode()).isTrue();
    assertThat(output.getOut()).doesNotContain("nobody-has-this-name").doesNotContain(wrong);
    assertThat(auditEvent(output, wrongPassword, "login.failed").at("/user/id").asString())
        .isEqualTo(known.id().value().toString());
    assertThat(auditEvent(output, ofSuspended, "login.failed").at("/user/id").asString())
        .isEqualTo(suspended.id().value().toString());
  }

  // A letter typed composed at registration and decomposed at login is one password.
  @Test
  void aPasswordLogsInWhateverTheFormOfItsLetters() throws Exception {
    User user =
        users.save(Builders.aUser().password(new Password("\u00e9".repeat(15)), encoder).build());

    HttpResponse<String> response = logIn(user.username().value(), "e\u0301".repeat(15), null);

    assertThat(response.statusCode()).isEqualTo(200);
  }

  // Login is public: a stale token sent along never turns it into a refusal.
  @Test
  void anExpiredTokenInTheHeaderIsIgnored() throws Exception {
    User user = users.save(Builders.aUser().password(PASSWORD, encoder).build());
    String stale = issuer.issue(user.id(), user.passwordHash(), clock.instant()).value();
    clock.advance(Duration.ofHours(1));

    HttpResponse<String> response = logIn(user.username().value(), PASSWORD.value(), stale);

    assertThat(response.statusCode()).isEqualTo(200);
  }

  @Test
  void brokenFieldsAreNamedWithTheCodesOfTheirRules() throws Exception {
    HttpResponse<String> response = post("{\"username\":\"ab\",\"password\":\"fourteen-chars\"}");

    assertThat(response.statusCode()).isEqualTo(400);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo("request.invalid");
    assertThat(problem.get("errors").valueStream().map(error -> error.get("code").asString()))
        .containsExactly("password.invalid", "username.invalid");
    assertThat(response.body()).doesNotContain("fourteen-chars");
  }

  @Test
  void missingFieldsAreRequired() throws Exception {
    HttpResponse<String> response = post("{}");

    assertThat(response.statusCode()).isEqualTo(400);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("errors").valueStream().map(error -> error.get("field").asString()))
        .containsExactly("password", "username");
    assertThat(problem.get("errors").valueStream().map(error -> error.get("code").asString()))
        .containsOnly("field.required");
  }

  private ObjectNode withoutRequestId(HttpResponse<String> response) {
    ObjectNode problem = (ObjectNode) json.readTree(response.body());
    problem.remove("requestId");
    return problem;
  }

  // The one audit line of the request, found by the request id the response carries.
  private JsonNode auditEvent(CapturedOutput output, HttpResponse<String> response, String action) {
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    List<JsonNode> events =
        output
            .getOut()
            .lines()
            .filter(line -> line.startsWith("{"))
            .map(json::readTree)
            .filter(line -> line.at("/log/logger").asString().equals("audit"))
            .filter(line -> line.at("/http/request/id").asString().equals(requestId))
            .toList();
    assertThat(events).hasSize(1);
    assertThat(events.getFirst().at("/event/action").asString()).isEqualTo(action);
    return events.getFirst();
  }

  private HttpResponse<String> logIn(String username, String password, @Nullable String token)
      throws IOException, InterruptedException {
    ObjectNode body = json.createObjectNode().put("username", username).put("password", password);
    return send(LOGIN, json.writeValueAsString(body), token);
  }

  private HttpResponse<String> post(String body) throws IOException, InterruptedException {
    return send(LOGIN, body, null);
  }

  private HttpResponse<String> send(String path, String body, @Nullable String token)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri(path))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path, String token)
      throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + token).build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
