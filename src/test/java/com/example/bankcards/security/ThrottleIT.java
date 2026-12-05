package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.User;
import com.example.bankcards.repository.UserRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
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
 * Guessing is slowed without locking anyone out: past its limit a username from an address, or an
 * address across usernames, waits until its oldest failure leaves the window.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R4")
@Tag("R15")
class ThrottleIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final Password PASSWORD = new Password("the-password-of-the-user");
  private static final String WRONG = "a-wrong-password-for-anyone";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private PasswordEncoder encoder;
  @Autowired private MutableClock clock;

  private String username = "";

  @BeforeEach
  void registerTheUser() {
    clock.set(Builders.NOW.plusSeconds(60));
    User user = users.save(Builders.aUser().password(PASSWORD, encoder).build());
    username = user.username().value();
  }

  @Test
  void theSixthFailureOfAPairIsTooManyAttemptsEvenWithTheRightPassword(CapturedOutput output)
      throws Exception {
    fail(5, username);

    HttpResponse<String> refused = logIn(username, PASSWORD.value());

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(refused.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(refused.headers().firstValue("Retry-After")).hasValue("900");
    assertThat(json.readTree(refused.body()).get("code").asString())
        .isEqualTo("auth.too_many_attempts");
    JsonNode event = auditEvent(output, refused);
    assertThat(event.at("/event/action").asString()).isEqualTo("login.throttled");
    assertThat(event.at("/event/reason").asString()).isEqualTo("pair");
    assertThat(event.at("/client/address").asString()).isEqualTo("127.0.0.1");
    assertThat(event.at("/user/id").isMissingNode()).isTrue();
  }

  @Test
  void theFiftyFirstFailureOfAnAddressAcrossUsernamesIsTooManyAttempts(CapturedOutput output)
      throws Exception {
    for (int i = 0; i < 50; i++) {
      assertThat(logIn("nobody-" + i, WRONG).statusCode()).isEqualTo(401);
    }

    HttpResponse<String> refused = logIn(username, PASSWORD.value());

    assertThat(refused.statusCode()).isEqualTo(429);
    assertThat(json.readTree(refused.body()).get("code").asString())
        .isEqualTo("auth.too_many_attempts");
    assertThat(auditEvent(output, refused).at("/event/reason").asString()).isEqualTo("address");
  }

  // Validation runs before the login, so a body that breaks a rule reserves nothing.
  @Test
  void anInvalidBodyCostsNoAttempt() throws Exception {
    for (int i = 0; i < 6; i++) {
      assertThat(logIn(username, "fourteen-chars").statusCode()).isEqualTo(400);
    }

    assertThat(logIn(username, PASSWORD.value()).statusCode()).isEqualTo(200);
  }

  @Test
  void movingTheClockPastTheWindowFreesThePair() throws Exception {
    fail(5, username);
    clock.advance(Duration.ofMinutes(15));

    assertThat(logIn(username, PASSWORD.value()).statusCode()).isEqualTo(200);
  }

  private void fail(int times, String name) throws Exception {
    for (int i = 0; i < times; i++) {
      assertThat(logIn(name, WRONG).statusCode()).isEqualTo(401);
    }
  }

  // The one audit line of the request, found by the request id the response carries.
  private JsonNode auditEvent(CapturedOutput output, HttpResponse<String> response) {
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
    return events.getFirst();
  }

  private HttpResponse<String> logIn(String name, String password)
      throws IOException, InterruptedException {
    ObjectNode body = json.createObjectNode().put("username", name).put("password", password);
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + LOGIN))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }
}
