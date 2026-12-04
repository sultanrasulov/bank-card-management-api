package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.method.HandlerMethod;

/**
 * Every operation gets the error responses its path, its method and its body can answer, so an
 * endpoint of a later phase is described by the same rule the day it appears.
 */
@Tag("R19")
class ErrorResponsesTest {

  private final ErrorResponses responses = new ErrorResponses();

  record Login(String username, String password) {}

  record Change(String currentPassword, String newPassword) {}

  record Issue(String cardholderId, String initialBalance) {}

  record Register(String username, String password, String role) {}

  @RequestMapping("/api/v1/auth")
  static class Auth {
    @PostMapping("/login")
    void logIn(@RequestBody Login body) {}
  }

  @RequestMapping("/api/v1/me")
  static class Me {
    @GetMapping("/cards")
    void cards() {}

    @GetMapping("/cards/{cardId}")
    void card(@PathVariable UUID cardId) {}

    @PutMapping("/password")
    void password(@RequestBody Change body) {}
  }

  @RequestMapping("/api/v1/admin")
  static class Admin {
    @PostMapping("/users")
    void register(@RequestBody Register body) {}

    @PostMapping("/cards")
    void issue(@RequestBody Issue body) {}

    @DeleteMapping("/cards/{cardId}")
    void close(@PathVariable UUID cardId) {}
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "Auth  | logIn    | auth  | 200 400 401 413 429 500",
        "Me    | cards    | me    | 200 400 401 403 500",
        "Me    | card     | me    | 200 400 401 403 404 500",
        "Me    | password | me    | 200 400 401 409 413 429 500",
        "Admin | register | admin | 200 400 401 403 409 413 500",
        "Admin | issue    | admin | 200 400 401 403 404 409 413 500",
        "Admin | close    | admin | 200 400 401 403 404 409 500"
      })
  void anOperationGetsTheErrorsItCanAnswerAndTheTagOfItsArea(
      String controller, String method, String area, String statuses) throws Exception {
    Operation operation = responses.customize(anOperation(), handler(controller, method));

    assertThat(operation.getResponses().keySet()).containsExactly(statuses.split(" "));
    assertThat(operation.getTags()).containsExactly(area);
  }

  @Test
  void anErrorRefersToItsSharedResponseAndTheSuccessCarriesTheRequestId() throws Exception {
    Operation operation = responses.customize(anOperation(), handler("Auth", "logIn"));

    assertThat(operation.getResponses())
        .hasEntrySatisfying(
            "429",
            response ->
                assertThat(response.get$ref()).isEqualTo("#/components/responses/TooManyRequests"))
        .hasEntrySatisfying(
            "200",
            response -> assertThat(response.getHeaders()).satisfies(ErrorResponsesTest::requestId));
  }

  @Test
  void everySharedResponseIsAProblemWithTheRequestId() {
    Components components = new Components();

    ErrorResponses.describe(components);

    assertThat(components.getResponses()).hasSize(8);
    assertThat(components.getResponses().values())
        .allSatisfy(response -> {
          assertThat(response.getDescription()).isNotBlank();
          assertThat(response.getContent())
              .hasEntrySatisfying(
                  "application/problem+json",
                  media ->
                      assertThat(media.getSchema().get$ref())
                          .isEqualTo("#/components/schemas/Problem"));
          requestId(response.getHeaders());
        });
    assertThat(components.getResponses())
        .hasEntrySatisfying(
            "TooManyRequests",
            response -> assertThat(response.getHeaders()).containsKey("Retry-After"))
        .hasEntrySatisfying(
            "Unauthorized",
            response -> assertThat(response.getHeaders()).containsKey("WWW-Authenticate"));
    assertThat(components.getHeaders())
        .containsOnlyKeys("X-Request-Id", "Retry-After", "WWW-Authenticate");
  }

  private static void requestId(Map<String, Header> headers) {
    assertThat(headers)
        .hasEntrySatisfying(
            "X-Request-Id",
            header -> assertThat(header.get$ref()).isEqualTo("#/components/headers/X-Request-Id"));
  }

  private static Operation anOperation() {
    Operation operation = new Operation();
    operation.setResponses(new ApiResponses().addApiResponse("200", new ApiResponse()));
    return operation;
  }

  private static HandlerMethod handler(String controller, String name) throws Exception {
    Class<?> type = Class.forName(ErrorResponsesTest.class.getName() + "$" + controller);
    Method method =
        Arrays.stream(type.getDeclaredMethods())
            .filter(candidate -> candidate.getName().equals(name))
            .findFirst()
            .orElseThrow();
    return new HandlerMethod(type.getDeclaredConstructor().newInstance(), method);
  }
}
