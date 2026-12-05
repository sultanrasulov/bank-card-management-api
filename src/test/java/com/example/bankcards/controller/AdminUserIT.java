package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.RaceGate;
import com.example.bankcards.TestKeys;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.TokenIssuer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** An admin registers users and reads them by identifier. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R7")
@Tag("R15")
@Tag("R16")
class AdminUserIT {

  private static final String USERS = "/api/v1/admin/users";
  private static final String PASSWORD = "the-password-of-a-new-user";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;
  @Autowired private RaceGate gate;
  @Autowired private JdbcTemplate jdbc;

  private @Nullable User admin;
  private String token = "";

  @BeforeEach
  void theFirstAdminCalls() {
    admin = users.findByUsername(new Username(TestKeys.ADMIN_USERNAME)).orElseThrow();
    token = issuer.issue(admin.id(), admin.passwordHash(), clock.instant()).value();
  }

  @Test
  void aRegisteredUserIsFoundWhereTheResponseSays() throws Exception {
    HttpResponse<String> registered = register("Anna", "USER");

    assertThat(registered.statusCode()).isEqualTo(201);
    JsonNode user = json.readTree(registered.body());
    assertThat(user.propertyNames())
        .containsExactly("id", "username", "role", "status", "registeredAt");
    assertThat(user.get("username").asString()).isEqualTo("anna");
    assertThat(user.get("role").asString()).isEqualTo("USER");
    assertThat(user.get("status").asString()).isEqualTo("ACTIVE");
    assertThat(user.get("registeredAt").asString()).isEqualTo(MutableClock.START.toString());
    assertThat(UUID.fromString(user.get("id").asString()).version()).isEqualTo(7);
    String location = registered.headers().firstValue("Location").orElseThrow();
    assertThat(location).isEqualTo(USERS + "/" + user.get("id").asString());

    HttpResponse<String> read = send("GET", location, null);

    assertThat(read.statusCode()).isEqualTo(200);
    assertThat(json.readTree(read.body())).isEqualTo(user);
  }

  @Test
  void theRowHoldsAHashAndNeverThePassword() throws Exception {
    String id = json.readTree(register("anna", "USER").body()).get("id").asString();

    String hash =
        jdbc.queryForObject("select password_hash from users where id = ?::uuid", String.class, id);
    assertThat(hash).startsWith("{bcrypt}$2a$").doesNotContain(PASSWORD);
  }

  @Test
  void aNameAnotherUserHasIsADuplicateWhateverItsCase() throws Exception {
    register("anna", "USER");

    HttpResponse<String> second = register("ANNA", "ADMIN");

    assertProblem(second, 409, "user.duplicate_username");
    assertThat(users.count()).isEqualTo(2);
  }

  // Both pass the check before either writes, so the unique index answers the second; the log
  // names neither the user nor any value of the refused row.
  @Test
  void twoRegistrationsOfOneNameAtOnceRegisterOne(CapturedOutput output) throws Exception {
    gate.arm("existsByUsername");

    CompletableFuture<HttpResponse<String>> first = registerAsync("racing.anna");
    CompletableFuture<HttpResponse<String>> second = registerAsync("racing.anna");
    List<HttpResponse<String>> responses = List.of(first.get(), second.get());
    gate.assertRaced();

    assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
    HttpResponse<String> refused =
        responses.stream().filter(response -> response.statusCode() == 409).findFirst().get();
    assertProblem(refused, 409, "user.duplicate_username");
    assertThat(users.count()).isEqualTo(2);
    assertThat(output.getOut()).doesNotContain("racing.anna", "Key (", "Failing row");
  }

  @Test
  void aCheckBrokenByADirectInsertQuotesNoValueOfTheRow(CapturedOutput output) {
    String forbidden = "Not.A.Valid.Name";

    assertThatExceptionOfType(DataIntegrityViolationException.class)
        .isThrownBy(() ->
            jdbc.update(
                "insert into users (id, username, password_hash, role, status, registered_at,"
                    + " password_changed_at, version) values (gen_random_uuid(), ?, 'x', 'USER',"
                    + " 'ACTIVE', now(), now(), 0)",
                forbidden))
        .satisfies(refused -> {
          assertThat(refused).hasStackTraceContaining("ck_users_username");
          assertThat(refused.getMostSpecificCause().getMessage())
              .doesNotContain(forbidden, "Failing row");
        });
    assertThat(output.getOut()).doesNotContain(forbidden);
  }

  @Test
  void anUnknownUserIsNotFound() throws Exception {
    assertProblem(send("GET", USERS + "/" + UUID.randomUUID(), null), 404, "user.not_found");
  }

  @Test
  void theNilIdentifierIsInvalidAndNamesTheParameter() throws Exception {
    JsonNode problem =
        assertProblem(
            send("GET", USERS + "/00000000-0000-0000-0000-000000000000", null),
            400,
            "request.invalid");

    assertThat(problem.at("/errors/0/field").asString()).isEqualTo("userId");
    assertThat(problem.at("/errors/0/code").asString()).isEqualTo("identifier.invalid");
  }

  @Test
  void anIdentifierThatIsNoUuidIsMalformed() throws Exception {
    assertProblem(send("GET", USERS + "/not-a-uuid", null), 400, "request.malformed");
  }

  // Written after the commit, while the request's context still names the admin who registered.
  @Test
  void aRegistrationIsAuditedWithTheAdminAndTheNewUser(CapturedOutput output) throws Exception {
    HttpResponse<String> registered = register("anna", "USER");
    String id = json.readTree(registered.body()).get("id").asString();
    String requestId = registered.headers().firstValue("X-Request-Id").orElseThrow();

    List<JsonNode> events =
        output
            .getOut()
            .lines()
            .filter(line -> line.startsWith("{"))
            .map(json::readTree)
            .filter(line -> line.at("/log/logger").asString().equals("audit"))
            .filter(line -> line.at("/http/request/id").asString().equals(requestId))
            .toList();
    assertThat(events)
        .singleElement()
        .satisfies(event -> {
          assertThat(event.at("/event/action").asString()).isEqualTo("user.registered");
          assertThat(event.at("/user/id").asString())
              .isEqualTo(Objects.requireNonNull(admin).id().value().toString());
          assertThat(event.at("/user/target/id").asString()).isEqualTo(id);
          assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
        });
    assertThat(output.getOut()).doesNotContain(PASSWORD);
  }

  private JsonNode assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo(code);
    return problem;
  }

  private HttpResponse<String> register(String username, String role)
      throws IOException, InterruptedException {
    return send("POST", USERS, body(username, role));
  }

  private CompletableFuture<HttpResponse<String>> registerAsync(String username) {
    return client.sendAsync(
        request("POST", USERS, body(username, "USER")), HttpResponse.BodyHandlers.ofString());
  }

  private String body(String username, String role) {
    ObjectNode body =
        json.createObjectNode()
            .put("username", username)
            .put("password", PASSWORD)
            .put("role", role);
    return json.writeValueAsString(body);
  }

  private HttpResponse<String> send(String method, String path, @Nullable String body)
      throws IOException, InterruptedException {
    return client.send(request(method, path, body), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest request(String method, String path, @Nullable String body) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .header("Authorization", "Bearer " + token);
    if (body == null) {
      return request.method(method, HttpRequest.BodyPublishers.noBody()).build();
    }
    return request
        .header("Content-Type", "application/json")
        .method(method, HttpRequest.BodyPublishers.ofString(body))
        .build();
  }
}
