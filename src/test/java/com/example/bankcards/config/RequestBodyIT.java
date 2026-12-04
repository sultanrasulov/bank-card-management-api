package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.User;
import com.example.bankcards.repository.UserRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/**
 * A request body is read strictly: each body below would log a user in, be refused as a wrong
 * login, or be named a broken field, if the rule that refuses it as malformed were missing.
 */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
@Tag("R15")
class RequestBodyIT {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final Password PASSWORD = new Password("the-password-of-the-user");
  private static final String OTHER = "another-password-of-the-user";
  private static final int LIMIT = 16 * 1024;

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

  @ParameterizedTest
  @ValueSource(
      strings = {
        "an unknown property",
        "a number for the username",
        "the password twice",
        "content after the value",
        "a password of 1025 characters"
      })
  void aBodyThatBreaksARuleOfReadingIsMalformed(String change, CapturedOutput output)
      throws Exception {
    String body = body(change);

    HttpResponse<String> response = send(LOGIN, "application/json", "application/json", body);

    assertThat(response.statusCode()).isEqualTo(400);
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("request.malformed");
    for (String value : values(change)) {
      assertThat(response.body()).doesNotContain(value);
      assertThat(output.getOut()).doesNotContain(value);
    }
  }

  // The size filter counts the bytes as the JSON reader takes them, so a body of unknown length
  // stops at the limit.
  @Test
  void aChunkedBodyAboveTheLimitIsTooLarge() throws Exception {
    byte[] body =
        (" ".repeat(LIMIT) + "{\"username\":\"" + username + "\"}")
            .getBytes(StandardCharsets.UTF_8);
    HttpRequest request =
        HttpRequest.newBuilder(uri(LOGIN))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)))
            .build();

    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(413);
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("request.too_large");
  }

  @Test
  void aBodyThatIsNotJsonIsAnUnsupportedMediaType() throws Exception {
    HttpResponse<String> response =
        send(LOGIN, "text/plain", "application/json", body("nothing changed"));

    assertThat(response.statusCode()).isEqualTo(415);
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("request.unsupported_media_type");
  }

  @Test
  void aClientThatAcceptsNoJsonIsNotAcceptable() throws Exception {
    HttpResponse<String> response =
        send(LOGIN, "application/json", "text/plain", body("nothing changed"));

    assertThat(response.statusCode()).isEqualTo(406);
    assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
    assertThat(json.readTree(response.body()).get("code").asString())
        .isEqualTo("request.not_acceptable");
  }

  private String body(String change) {
    String password = PASSWORD.value();
    return switch (change) {
      case "nothing changed" -> login(username, password);
      case "an unknown property" ->
          "{\"username\":\""
              + username
              + "\",\"password\":\""
              + password
              + "\",\"role\":\"marker-of-the-role\"}";
      case "a number for the username" ->
          "{\"username\":987654321,\"password\":\"" + password + "\"}";
      case "the password twice" ->
          "{\"username\":\""
              + username
              + "\",\"password\":\""
              + OTHER
              + "\",\"password\":\""
              + password
              + "\"}";
      case "content after the value" -> login(username, password) + "}{";
      case "a password of 1025 characters" -> login(username, "p".repeat(1025));
      default -> throw new IllegalArgumentException(change);
    };
  }

  // The values a refused body carries, none of which may be echoed.
  private String[] values(String change) {
    return switch (change) {
      case "an unknown property" -> new String[] {"marker-of-the-role", PASSWORD.value()};
      case "a number for the username" -> new String[] {"987654321", PASSWORD.value()};
      case "the password twice" -> new String[] {OTHER, PASSWORD.value()};
      case "a password of 1025 characters" -> new String[] {"p".repeat(64)};
      default -> new String[] {PASSWORD.value()};
    };
  }

  private static String login(String username, String password) {
    return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
  }

  private HttpResponse<String> send(String path, String contentType, String accept, String body)
      throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(uri(path))
            .header("Content-Type", contentType)
            .header("Accept", accept)
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
    return client.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private URI uri(String path) {
    return URI.create("http://localhost:" + port + path);
  }
}
