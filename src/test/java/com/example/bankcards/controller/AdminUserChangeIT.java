package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.RaceGate;
import com.example.bankcards.StatementRecorder;
import com.example.bankcards.TestKeys;
import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.CardRepository;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.TokenIssuer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** An admin sets a user's role and password, and suspends and reactivates the user. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R7")
@Tag("R15")
class AdminUserChangeIT {

  private static final String USERS = "/api/v1/admin/users";
  private static final String PASSWORD = "the-password-of-a-new-user";
  private static final String NEW_PASSWORD = "the-password-an-admin-sets";
  private static final String LOCK = "for no key update";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private CardRepository cards;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;
  @Autowired private RaceGate gate;
  @Autowired private StatementRecorder recorder;

  private UserId admin = new UserId(UUID.randomUUID());
  private String token = "";

  @BeforeEach
  void theFirstAdminCalls() {
    admin = users.findByUsername(new Username(TestKeys.ADMIN_USERNAME)).orElseThrow().id();
    token = tokenOf(admin);
  }

  @Test
  void aRoleIsSetAndKept() throws Exception {
    UserId anna = register("anna", "USER");

    HttpResponse<String> changed = setRole(token, anna, "ADMIN");

    assertThat(changed.statusCode()).isEqualTo(200);
    assertThat(json.readTree(changed.body()).get("role").asString()).isEqualTo("ADMIN");
    assertThat(users.findById(anna).orElseThrow().role()).isEqualTo(Role.ADMIN);
  }

  @Test
  @Tag("R16")
  void aPasswordIsSetAndOnlyItLogsIn() throws Exception {
    UserId anna = register("anna", "USER");

    HttpResponse<String> set = setPassword(token, anna, NEW_PASSWORD);

    assertThat(set.statusCode()).isEqualTo(204);
    assertThat(set.body()).isEmpty();
    assertThat(logIn("anna", NEW_PASSWORD).statusCode()).isEqualTo(200);
    assertProblem(logIn("anna", PASSWORD), 401, "auth.invalid_credentials");
  }

  @Test
  void aUserIsSuspendedAndReactivatedOnceEach() throws Exception {
    UserId anna = register("anna", "USER");

    HttpResponse<String> suspended = send(token, "POST", path(anna, "/suspend"), null);
    assertThat(suspended.statusCode()).isEqualTo(200);
    assertThat(json.readTree(suspended.body()).get("status").asString()).isEqualTo("SUSPENDED");
    assertProblem(
        send(token, "POST", path(anna, "/suspend"), null), 409, "user.invalid_status_transition");

    HttpResponse<String> reactivated = send(token, "POST", path(anna, "/reactivate"), null);
    assertThat(reactivated.statusCode()).isEqualTo(200);
    assertThat(json.readTree(reactivated.body()).get("status").asString()).isEqualTo("ACTIVE");
    assertProblem(
        send(token, "POST", path(anna, "/reactivate"), null),
        409,
        "user.invalid_status_transition");
  }

  @Test
  void anAdminDoesNotSuspendDemoteOrResetThemselves() throws Exception {
    assertProblem(setRole(token, admin, "USER"), 409, "user.self_modification");
    assertProblem(
        send(token, "POST", path(admin, "/suspend"), null), 409, "user.self_modification");
    assertProblem(setPassword(token, admin, NEW_PASSWORD), 409, "user.self_modification");

    User unchanged = users.findById(admin).orElseThrow();
    assertThat(unchanged.role()).isEqualTo(Role.ADMIN);
    assertThat(unchanged.status()).isEqualTo(UserStatus.ACTIVE);
    assertThat(unchanged.passwordChangedAt().value()).isEqualTo(MutableClock.START);
  }

  @Test
  void aCustomerWhoHoldsAnOpenCardIsNotPromoted() throws Exception {
    UserId anna = register("anna", "USER");
    cards.save(Builders.aCard(users.findById(anna).orElseThrow()).build());

    assertProblem(setRole(token, anna, "ADMIN"), 409, "user.holds_cards");
    assertThat(users.findById(anna).orElseThrow().role()).isEqualTo(Role.USER);
  }

  @Test
  void aCustomerWhoseCardsAreClosedIsPromoted() throws Exception {
    UserId anna = register("anna", "USER");
    Card card = Builders.aCard(users.findById(anna).orElseThrow()).initialBalance("0.00").build();
    card.close(Builders.NOW);
    cards.save(card);

    assertThat(setRole(token, anna, "ADMIN").statusCode()).isEqualTo(200);
  }

  // Setting the role a user has changes nothing, so it takes no lock, even on oneself.
  @Test
  void theRoleAnAdminHasIsSetWithoutALock() throws Exception {
    recorder.clear();

    HttpResponse<String> unchanged = setRole(token, admin, "ADMIN");

    assertThat(unchanged.statusCode()).isEqualTo(200);
    assertThat(recorder.statements()).noneMatch(statement -> statement.contains(LOCK));
  }

  // The counterpart of the test above: the recorder sees the lock when a change takes one.
  @Test
  void demotingAnActiveAdminLocksTheActiveAdmins() throws Exception {
    UserId bob = register("bob", "ADMIN");
    recorder.clear();

    assertThat(setRole(token, bob, "USER").statusCode()).isEqualTo(200);
    assertThat(recorder.statements()).anyMatch(statement -> statement.contains(LOCK));
  }

  @Test
  void aSuspendedAdminIsDemotedWithoutALock() throws Exception {
    UserId bob = register("bob", "ADMIN");
    send(token, "POST", path(bob, "/suspend"), null);
    recorder.clear();

    assertThat(setRole(token, bob, "USER").statusCode()).isEqualTo(200);
    assertThat(recorder.statements()).noneMatch(statement -> statement.contains(LOCK));
  }

  // The clock stands still: a reset ends even a token issued at its very moment.
  @Test
  @Tag("R16")
  void aResetEndsEveryEarlierToken() throws Exception {
    UserId bob = register("bob", "ADMIN");
    String earlier = tokenOf(bob);

    assertThat(setPassword(token, bob, NEW_PASSWORD).statusCode()).isEqualTo(204);

    assertProblem(send(earlier, "GET", USERS, null), 401, "auth.unauthenticated");
    assertThat(send(tokenOf(bob), "GET", USERS, null).statusCode()).isEqualTo(200);
  }

  // Each hash has its own salt, so even the same password set again makes a new one.
  @Test
  @Tag("R16")
  void aResetToTheSamePasswordStillEndsEarlierTokens() throws Exception {
    UserId bob = register("bob", "ADMIN");
    String earlier = tokenOf(bob);

    assertThat(setPassword(token, bob, PASSWORD).statusCode()).isEqualTo(204);

    assertProblem(send(earlier, "GET", USERS, null), 401, "auth.unauthenticated");
  }

  // A suspension ends the user's tokens at once; an unexpired one works again after reactivation.
  @Test
  void aSuspensionStopsTheTokensUntilAReactivation() throws Exception {
    UserId bob = register("bob", "ADMIN");
    String bobs = tokenOf(bob);

    send(token, "POST", path(bob, "/suspend"), null);
    assertProblem(send(bobs, "GET", USERS, null), 401, "auth.unauthenticated");

    send(token, "POST", path(bob, "/reactivate"), null);
    assertThat(send(bobs, "GET", USERS, null).statusCode()).isEqualTo(200);
  }

  // Each admin's token passed while both were active; held after the load, both then race for the
  // lock, and the second finds no active admin other than its target.
  @Test
  void twoAdminsDemotingEachOtherLeaveOneActiveAdmin() throws Exception {
    UserId bob = register("bob", "ADMIN");
    String bobs = tokenOf(bob);
    gate.arm("findToChangeById");

    CompletableFuture<HttpResponse<String>> first = sendAsync(token, path(bob, "/role"), "USER");
    CompletableFuture<HttpResponse<String>> second = sendAsync(bobs, path(admin, "/role"), "USER");
    List<HttpResponse<String>> responses = List.of(first.get(), second.get());
    gate.assertRaced();

    assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 409);
    assertProblem(refused(responses), 409, "user.last_active_admin");
    assertThat(users.findAll())
        .filteredOn(user -> user.role() == Role.ADMIN && user.status() == UserStatus.ACTIVE)
        .hasSize(1);
  }

  // Both read the active user; the second's write meets the version the first committed.
  @Test
  void twoSuspensionsOfOneUserSuspendItOnce() throws Exception {
    UserId anna = register("anna", "USER");
    gate.arm("findToChangeById");

    CompletableFuture<HttpResponse<String>> first =
        sendAsync(token, "POST", path(anna, "/suspend"), null);
    CompletableFuture<HttpResponse<String>> second =
        sendAsync(token, "POST", path(anna, "/suspend"), null);
    List<HttpResponse<String>> responses = List.of(first.get(), second.get());
    gate.assertRaced();

    assertThat(responses).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 409);
    assertProblem(refused(responses), 409, "request.concurrent_modification");
  }

  @Test
  void everyChangeIsAuditedWithTheAdminTheUserAndTheAddress(CapturedOutput output)
      throws Exception {
    UserId anna = register("anna", "USER");

    JsonNode roleChanged = event(output, setRole(token, anna, "ADMIN"));
    JsonNode reset = event(output, setPassword(token, anna, NEW_PASSWORD));
    JsonNode suspended = event(output, send(token, "POST", path(anna, "/suspend"), null));
    JsonNode reactivated = event(output, send(token, "POST", path(anna, "/reactivate"), null));

    assertThat(roleChanged.at("/event/action").asString()).isEqualTo("user.role_changed");
    assertThat(roleChanged.at("/user/target/roles").asString()).isEqualTo("ADMIN");
    assertThat(reset.at("/event/action").asString()).isEqualTo("password.reset");
    assertThat(suspended.at("/event/action").asString()).isEqualTo("user.suspended");
    assertThat(reactivated.at("/event/action").asString()).isEqualTo("user.reactivated");
    assertThat(List.of(roleChanged, reset, suspended, reactivated))
        .allSatisfy(event -> {
          assertThat(event.at("/user/id").asString()).isEqualTo(admin.value().toString());
          assertThat(event.at("/user/target/id").asString()).isEqualTo(anna.value().toString());
          assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
        });
    assertThat(output.getOut()).doesNotContain(NEW_PASSWORD);
  }

  // Nothing changes, so nothing is recorded.
  @Test
  void theRoleAUserHasIsSetWithoutAnEvent(CapturedOutput output) throws Exception {
    UserId anna = register("anna", "USER");

    HttpResponse<String> unchanged = setRole(token, anna, "USER");

    assertThat(unchanged.statusCode()).isEqualTo(200);
    assertThat(events(output, unchanged)).isEmpty();
  }

  private JsonNode event(CapturedOutput output, HttpResponse<String> response) {
    assertThat(response.statusCode()).isLessThan(300);
    List<JsonNode> events = events(output, response);
    assertThat(events).hasSize(1);
    return events.getFirst();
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

  private static HttpResponse<String> refused(List<HttpResponse<String>> responses) {
    return responses.stream().filter(response -> response.statusCode() == 409).findFirst().get();
  }

  private JsonNode assertProblem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo(code);
    return problem;
  }

  private String tokenOf(UserId user) {
    PasswordHash hash = users.findById(user).orElseThrow().passwordHash();
    return issuer.issue(user, hash, clock.instant()).value();
  }

  private UserId register(String username, String role) throws Exception {
    String body =
        json.writeValueAsString(
            json.createObjectNode()
                .put("username", username)
                .put("password", PASSWORD)
                .put("role", role));
    HttpResponse<String> registered = send(token, "POST", USERS, body);
    assertThat(registered.statusCode()).isEqualTo(201);
    return new UserId(UUID.fromString(json.readTree(registered.body()).get("id").asString()));
  }

  private HttpResponse<String> setRole(String caller, UserId user, String role)
      throws IOException, InterruptedException {
    return send(caller, "PUT", path(user, "/role"), roleBody(role));
  }

  private HttpResponse<String> setPassword(String caller, UserId user, String password)
      throws IOException, InterruptedException {
    String body = json.writeValueAsString(json.createObjectNode().put("password", password));
    return send(caller, "PUT", path(user, "/password"), body);
  }

  private HttpResponse<String> logIn(String username, String password)
      throws IOException, InterruptedException {
    String body =
        json.writeValueAsString(
            json.createObjectNode().put("username", username).put("password", password));
    HttpRequest request =
        HttpRequest.newBuilder(uri("/api/v1/auth/login"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private String roleBody(String role) {
    return json.writeValueAsString(json.createObjectNode().put("role", role));
  }

  private static String path(UserId user, String action) {
    return USERS + "/" + user.value() + action;
  }

  private HttpResponse<String> send(
      String caller, String method, String path, @Nullable String body)
      throws IOException, InterruptedException {
    return client.send(request(caller, method, path, body), HttpResponse.BodyHandlers.ofString());
  }

  private CompletableFuture<HttpResponse<String>> sendAsync(
      String caller, String path, String role) {
    return sendAsync(caller, "PUT", path, roleBody(role));
  }

  private CompletableFuture<HttpResponse<String>> sendAsync(
      String caller, String method, String path, @Nullable String body) {
    return client.sendAsync(
        request(caller, method, path, body), HttpResponse.BodyHandlers.ofString());
  }

  private HttpRequest request(String caller, String method, String path, @Nullable String body) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(uri(path)).header("Authorization", "Bearer " + caller);
    if (body == null) {
      return request.method(method, HttpRequest.BodyPublishers.noBody()).build();
    }
    return request
        .header("Content-Type", "application/json")
        .method(method, HttpRequest.BodyPublishers.ofString(body))
        .build();
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
