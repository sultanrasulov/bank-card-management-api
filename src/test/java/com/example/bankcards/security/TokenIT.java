package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.FailingFilter;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.Tokens;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.repository.UserRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A token is checked on every request against its signature, its claims and its user's current
 * state; every refusal is the same 401 to the client, and its reason goes to the audit log.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R4")
@Tag("R5")
@Tag("R15")
class TokenIT {

  // The moment the test users register: their password counts as set then.
  private static final Instant REGISTERED = Builders.NOW;
  private static final String INVALID_TOKEN = "Bearer error=\"invalid_token\"";

  // Strict, so a line that names a field twice fails to parse.
  private final JsonMapper json =
      JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Value("${bank.token.signing-key}")
  private String signingKey;

  @Autowired private TokenIssuer issuer;
  @Autowired private UserRepository users;
  @Autowired private MutableClock clock;

  @BeforeEach
  void startAfterTheUsersRegister() {
    clock.set(REGISTERED.plusSeconds(60));
  }

  @Test
  void aValidTokenOfAnAdminReachesTheAdminPaths() throws Exception {
    User admin = users.save(Builders.aUser().role(Role.ADMIN).build());

    HttpResponse<String> response = get("/api/v1/admin/nothing", tokenFor(admin));

    problem(response, 404, "request.not_found");
  }

  @Test
  void aValidTokenOfACardholderReachesTheCardholderPaths() throws Exception {
    User cardholder = users.save(Builders.aUser().build());

    problem(get("/api/v1/me/nothing", tokenFor(cardholder)), 404, "request.not_found");
  }

  @Test
  void aCardholderOnAnAdminPathIsForbiddenAndAudited(CapturedOutput output) throws Exception {
    User cardholder = users.save(Builders.aUser().build());

    HttpResponse<String> response = get("/api/v1/admin/users", tokenFor(cardholder));

    problem(response, 403, "auth.forbidden");
    JsonNode event = auditEvent(output, response, "access.denied");
    assertThat(event.at("/url/path").asString()).isEqualTo("/api/v1/admin/users");
    assertThat(event.at("/user/roles").asString()).isEqualTo("USER");
    assertThat(event.at("/user/id").asString()).isEqualTo(cardholder.id().value().toString());
    assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
  }

  @Test
  void anAdminIsNotACardholder() throws Exception {
    User admin = users.save(Builders.aUser().role(Role.ADMIN).build());

    problem(get("/api/v1/me/cards", tokenFor(admin)), 403, "auth.forbidden");
  }

  @Test
  void aChangedRoleAppliesToTheNextRequestWithTheSameToken() throws Exception {
    User user = users.save(Builders.aUser().build());
    String token = tokenFor(user);
    problem(get("/api/v1/admin/nothing", token), 403, "auth.forbidden");

    User stored = users.findById(user.id()).orElseThrow();
    stored.changeRole(Role.ADMIN);
    users.save(stored);

    problem(get("/api/v1/admin/nothing", token), 404, "request.not_found");
  }

  @Test
  void withoutATokenTheChallengeNamesOnlyTheScheme() throws Exception {
    HttpResponse<String> response = get("/api/v1/me/cards", null);

    problem(response, 401, "auth.unauthenticated");
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "alg none",
        "another key",
        "another algorithm",
        "another typ",
        "another issuer",
        "no pfp"
      })
  void aForgedTokenIsRefusedAsInvalid(String change, CapturedOutput output) throws Exception {
    User user = users.save(Builders.aUser().build());

    HttpResponse<String> response = get("/api/v1/me/cards", forged(change, user));

    assertRefused(output, response, "invalid");
  }

  @Test
  void aTokenAtItsExpiryIsRefusedAsExpired(CapturedOutput output) throws Exception {
    User user = users.save(Builders.aUser().build());
    clock.set(clock.instant().truncatedTo(ChronoUnit.SECONDS));
    String token = tokenFor(user);
    clock.advance(Duration.ofMinutes(30));

    assertRefused(output, get("/api/v1/me/cards", token), "expired");
  }

  @Test
  void aTokenOneSecondBeforeItsExpiryIsAccepted() throws Exception {
    User user = users.save(Builders.aUser().build());
    clock.set(clock.instant().truncatedTo(ChronoUnit.SECONDS));
    String token = tokenFor(user);
    clock.advance(Duration.ofMinutes(30).minusSeconds(1));

    problem(get("/api/v1/me/nothing", token), 404, "request.not_found");
  }

  @ParameterizedTest
  @ValueSource(strings = {"not-a-uuid", "00000000-0000-0000-0000-000000000000"})
  void aTokenWhoseSubjectIsNoUserIdentifierIsRefusedAsInvalid(String subject, CapturedOutput output)
      throws Exception {
    String token = signed(subject, clock.instant());

    assertRefused(output, get("/api/v1/me/cards", token), "invalid");
  }

  @Test
  void aTokenOfAnUnknownUserIsRefused(CapturedOutput output) throws Exception {
    String token = signed(UUID.randomUUID().toString(), clock.instant());

    assertRefused(output, get("/api/v1/me/cards", token), "unknown_user");
  }

  @Test
  void aTokenOfASuspendedUserIsRefusedAtOnce(CapturedOutput output) throws Exception {
    User user = users.save(Builders.aUser().build());
    String token = tokenFor(user);
    User stored = users.findById(user.id()).orElseThrow();
    stored.suspend();
    users.save(stored);

    HttpResponse<String> response = get("/api/v1/me/cards", token);

    JsonNode event = assertRefused(output, response, "suspended");
    assertThat(event.at("/user/id").asString()).isEqualTo(user.id().value().toString());
  }

  // The clock stands still: a token issued at the very moment of the change is refused.
  @Test
  void aTokenIssuedForThePasswordBeforeAChangeIsRefusedAsRevoked(CapturedOutput output)
      throws Exception {
    User user = users.save(Builders.aUser().build());
    String token = tokenFor(user);

    passwordChanged(user);

    JsonNode event = assertRefused(output, get("/api/v1/me/cards", token), "revoked");
    assertThat(event.at("/user/id").asString()).isEqualTo(user.id().value().toString());
  }

  @Test
  void aTokenThatCarriesAnotherFingerprintIsRefusedAsRevoked(CapturedOutput output)
      throws Exception {
    User user = users.save(Builders.aUser().build());

    String token = signed(user.id().value().toString(), clock.instant());

    assertRefused(output, get("/api/v1/me/cards", token), "revoked");
  }

  @Test
  void aTokenIssuedAfterAPasswordChangeIsAccepted() throws Exception {
    User user = passwordChanged(users.save(Builders.aUser().build()));

    problem(get("/api/v1/me/nothing", tokenFor(user)), 404, "request.not_found");
  }

  // The public paths never read the header, so a client that keeps sending a stale token still
  // reaches them.
  @ParameterizedTest
  @ValueSource(strings = {"/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"})
  void anExpiredTokenIsIgnoredOnAPublicPath(String path) throws Exception {
    User user = users.save(Builders.aUser().build());
    String token = tokenFor(user);
    clock.advance(Duration.ofHours(1));

    assertThat(get(path, token).statusCode()).isEqualTo(200);
  }

  // The container's error page is a dispatch of its own, after the request's filters have ended.
  @Test
  void aFaultAfterAuthenticationIsLoggedWithTheCaller(CapturedOutput output) throws Exception {
    User cardholder = users.save(Builders.aUser().build());

    HttpResponse<String> response =
        get(FailingFilter.THROWS_AFTER_AUTHENTICATION, tokenFor(cardholder));

    problem(response, 500, "internal");
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    List<JsonNode> errors =
        jsonLines(output).stream()
            .filter(line -> line.contains(FailingFilter.SECRET))
            .map(json::readTree)
            .toList();
    assertThat(errors).hasSize(1);
    assertThat(errors.getFirst().at("/http/request/id").asString()).isEqualTo(requestId);
    assertThat(errors.getFirst().at("/user/id").asString())
        .isEqualTo(cardholder.id().value().toString());
  }

  @Test
  void noLogLineNamesAFieldTwice(CapturedOutput output) throws Exception {
    User cardholder = users.save(Builders.aUser().build());
    get("/api/v1/admin/users", tokenFor(cardholder));
    get("/api/v1/me/cards", signed(UUID.randomUUID().toString(), clock.instant()));

    for (String line : jsonLines(output)) {
      json.readTree(line);
    }
  }

  private JsonNode assertRefused(
      CapturedOutput output, HttpResponse<String> response, String reason) {
    problem(response, 401, "auth.unauthenticated");
    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue(INVALID_TOKEN);
    assertThat(response.body()).doesNotContain(reason);
    JsonNode event = auditEvent(output, response, "token.refused");
    assertThat(event.at("/event/reason").asString()).isEqualTo(reason);
    assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
    return event;
  }

  // The one audit line of the request, found by the request id the response carries.
  private JsonNode auditEvent(CapturedOutput output, HttpResponse<String> response, String action) {
    String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
    List<JsonNode> events =
        jsonLines(output).stream()
            .map(json::readTree)
            .filter(line -> line.at("/log/logger").asString().equals("audit"))
            .filter(line -> line.at("/http/request/id").asString().equals(requestId))
            .toList();
    assertThat(events).hasSize(1);
    JsonNode event = events.getFirst();
    assertThat(event.at("/event/action").asString()).isEqualTo(action);
    return event;
  }

  private static List<String> jsonLines(CapturedOutput output) {
    return output.getOut().lines().filter(line -> line.startsWith("{")).toList();
  }

  private JsonNode problem(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).isEqualTo(status);
    JsonNode problem = json.readTree(response.body());
    assertThat(problem.get("code").asString()).isEqualTo(code);
    return problem;
  }

  // Every setting of a password makes a new hash, as each has its own salt.
  private User passwordChanged(User user) {
    User stored = users.findById(user.id()).orElseThrow();
    stored.changePassword(new PasswordHash("{bcrypt}$2a$12$changed"), clock.instant());
    return users.save(stored);
  }

  private String tokenFor(User user) {
    return issuer.issue(user.id(), user.passwordHash(), clock.instant()).value();
  }

  private String signed(String subject, Instant issuedAt) {
    return Tokens.signed(key(), MacAlgorithm.HS256, subject, issuedAt, header -> {}, claims -> {});
  }

  private String forged(String change, User user) {
    String subject = user.id().value().toString();
    Instant now = clock.instant();
    return switch (change) {
      case "alg none" -> Tokens.unsigned(subject, now);
      case "another key" ->
          Tokens.signed(new byte[32], MacAlgorithm.HS256, subject, now, h -> {}, c -> {});
      case "another algorithm" ->
          Tokens.signed(longerKey(), MacAlgorithm.HS384, subject, now, h -> {}, c -> {});
      case "another typ" ->
          Tokens.signed(key(), MacAlgorithm.HS256, subject, now, h -> h.type("at+jwt"), c -> {});
      case "another issuer" ->
          Tokens.signed(key(), MacAlgorithm.HS256, subject, now, h -> {}, c -> c.issuer("x"));
      case "no pfp" ->
          Tokens.signed(
              key(),
              MacAlgorithm.HS256,
              subject,
              now,
              h -> {},
              c -> c.claims(m -> m.remove("pfp")));
      default -> throw new IllegalArgumentException(change);
    };
  }

  private byte[] key() {
    return Tokens.keyBytes(signingKey);
  }

  // The service's key followed by more bytes: long enough for HS384.
  private byte[] longerKey() {
    byte[] key = new byte[48];
    System.arraycopy(key(), 0, key, 0, 32);
    return key;
  }

  private HttpResponse<String> get(String path, @Nullable String token)
      throws IOException, InterruptedException {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }
}
