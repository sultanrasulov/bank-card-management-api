package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.repository.UserRepository;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every endpoint of the API, called as nobody, as a cardholder and as an admin, answers as the
 * authorization table gives for its path. The endpoints come from Spring MVC's own mappings, so a
 * new one is walked the day it appears, and one under a path the table does not cover fails.
 */
@IntegrationTest
@Tag("R5")
@Tag("R15")
class AuthorizationWalkIT {

  private static final String API = "/api/v1/";

  private final HttpClient client = HttpClient.newHttpClient();
  private final JsonMapper json = JsonMapper.builder().build();

  @LocalServerPort private int port;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping mappings;

  @Autowired private UserRepository users;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;

  /** Who may call a path, by the first rule of the table that matches it. */
  enum Access {
    ANYONE,
    ANY_ROLE,
    CARDHOLDER,
    ADMIN;

    static Access of(String method, String path) {
      if (method.equals("POST") && path.equals(API + "auth/login")) {
        return ANYONE;
      }
      if (path.equals(API + "me/password")) {
        return ANY_ROLE;
      }
      if (path.startsWith(API + "me/")) {
        return CARDHOLDER;
      }
      if (path.startsWith(API + "admin/")) {
        return ADMIN;
      }
      throw new AssertionError(method + " " + path + " matches no rule of the authorization table");
    }

    /** The status the chain answers the caller with, or null when it lets the caller through. */
    @Nullable Integer refusal(@Nullable Role caller) {
      if (this == ANYONE) {
        return null;
      }
      if (caller == null) {
        return 401;
      }
      return switch (this) {
        case CARDHOLDER -> caller == Role.USER ? null : 403;
        case ADMIN -> caller == Role.ADMIN ? null : 403;
        default -> null;
      };
    }
  }

  record Endpoint(String method, String path) {}

  @TestFactory
  Stream<DynamicTest> everyEndpointAnswersEachCallerAsTheTableSays() {
    List<Endpoint> endpoints = endpoints();
    assertThat(endpoints)
        .contains(
            new Endpoint("POST", API + "auth/login"),
            new Endpoint("POST", API + "admin/users"),
            new Endpoint("GET", API + "admin/users/{userId}"));
    return endpoints.stream()
        .flatMap(endpoint ->
            Stream.of((Role) null, Role.USER, Role.ADMIN)
                .map(caller ->
                    DynamicTest.dynamicTest(
                        endpoint.method() + " " + endpoint.path() + " as " + caller,
                        () -> walk(endpoint, caller))));
  }

  private void walk(Endpoint endpoint, @Nullable Role caller) throws Exception {
    Integer expected = Access.of(endpoint.method(), endpoint.path()).refusal(caller);
    HttpResponse<String> response = send(endpoint, caller);

    if (expected == null) {
      assertThat(response.statusCode()).isNotIn(401, 403).isLessThan(500);
    } else {
      assertThat(response.statusCode()).isEqualTo(expected);
      String code = expected == 401 ? "auth.unauthenticated" : "auth.forbidden";
      assertThat(json.readTree(response.body()).get("code").asString()).isEqualTo(code);
    }
  }

  private List<Endpoint> endpoints() {
    List<Endpoint> endpoints = new ArrayList<>();
    for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
      for (String path : info.getPatternValues()) {
        if (path.startsWith(API)) {
          for (RequestMethod method : info.getMethodsCondition().getMethods()) {
            endpoints.add(new Endpoint(method.name(), path));
          }
        }
      }
    }
    return endpoints;
  }

  // Every path variable is an identifier, so a fresh one names nothing that exists.
  private HttpResponse<String> send(Endpoint endpoint, @Nullable Role caller)
      throws IOException, InterruptedException {
    String path = endpoint.path().replaceAll("\\{[^}]+}", UUID.randomUUID().toString());
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(endpoint.method(), HttpRequest.BodyPublishers.noBody());
    if (caller != null) {
      request.header("Authorization", "Bearer " + token(caller));
    }
    return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  // Tokens are issued after the users register, so neither predates its user's password.
  private String token(Role role) {
    clock.set(Builders.NOW.plusSeconds(60));
    User user = users.save(Builders.aUser().role(role).build());
    return issuer.issue(user.id(), clock.instant()).value();
  }
}
