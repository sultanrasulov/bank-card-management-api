package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.TestKeys;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.TokenIssuer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** An admin lists users, filtered, sorted and paged, against the database itself. */
@IntegrationTest
@Tag("R7")
@Tag("R14")
@Tag("R15")
class AdminUserListIT {

  private static final String USERS = "/api/v1/admin/users";

  private final JsonMapper json = JsonMapper.builder().build();
  private final HttpClient client = HttpClient.newHttpClient();

  @LocalServerPort private int port;

  @Autowired private UserRepository users;
  @Autowired private TokenIssuer issuer;
  @Autowired private MutableClock clock;

  private String token = "";

  @BeforeEach
  void theFirstAdminCalls() {
    User admin = users.findByUsername(new Username(TestKeys.ADMIN_USERNAME)).orElseThrow();
    token = issuer.issue(admin.id(), admin.passwordHash(), clock.instant()).value();
  }

  @Test
  void byDefaultTheListIsSortedByName() throws Exception {
    save("carol", Role.USER);
    save("anna", Role.USER);
    save("boris", Role.ADMIN);

    assertThat(names(list(""))).containsExactly("anna", "boris", "carol", TestKeys.ADMIN_USERNAME);
  }

  @Test
  void anAskedSortOrdersAsAsked() throws Exception {
    users.save(Builders.aUser().username("early").build());
    users.save(
        Builders.aUser().username("late").registeredAt(Builders.NOW.plusSeconds(60)).build());

    assertThat(names(list("?sort=registeredAt,desc")))
        .containsExactly("late", "early", TestKeys.ADMIN_USERNAME);
    assertThat(names(list("?sort=username,desc")))
        .containsExactly("late", TestKeys.ADMIN_USERNAME, "early");
  }

  // Five users registered at one instant: only the identifier orders them, page after page.
  @Test
  void pagesStayStableWhenTheSortKeysTie() throws Exception {
    List<User> tied = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      tied.add(users.save(Builders.aUser().build()));
    }
    // PostgreSQL orders a uuid by its bytes, unsigned, as its text sorts; UUID.compareTo compares
    // signed halves, and puts one whose first bit is set first.
    List<String> expected =
        tied.stream().map(user -> user.id().value().toString()).sorted().toList();

    List<String> walked = new ArrayList<>();
    for (int page = 0; page < 3; page++) {
      JsonNode response = list("?sort=registeredAt,desc&size=2&page=" + page);
      response
          .get("content")
          .valueStream()
          .map(user -> user.get("id").asString())
          .filter(expected::contains)
          .forEach(walked::add);
    }

    assertThat(walked).containsExactlyElementsOf(expected);
  }

  @Test
  void aPageSaysWhereItLies() throws Exception {
    for (int i = 0; i < 4; i++) {
      users.save(Builders.aUser().build());
    }

    JsonNode response = list("?size=2&page=1");

    assertThat(response.get("content").size()).isEqualTo(2);
    assertThat(response.at("/page/number").asInt()).isOne();
    assertThat(response.at("/page/size").asInt()).isEqualTo(2);
    assertThat(response.at("/page/totalElements").asLong()).isEqualTo(5);
    assertThat(response.at("/page/totalPages").asInt()).isEqualTo(3);
  }

  // The offset of the last page allowed, its number times its size, still fits the int JPA takes.
  @Test
  void theLastPageNumberAllowedIsAnEmptyPage() throws Exception {
    assertThat(names(list("?page=21474836&size=100"))).isEmpty();
  }

  @Test
  void eachFilterNarrowsTheList() throws Exception {
    save("anna", Role.USER);
    save("anton", Role.ADMIN);
    User suspended = Builders.aUser().username("boris").build();
    suspended.suspend();
    users.save(suspended);

    assertThat(names(list("?role=ADMIN"))).containsExactly("anton", TestKeys.ADMIN_USERNAME);
    assertThat(names(list("?status=SUSPENDED"))).containsExactly("boris");
    assertThat(names(list("?username=an"))).containsExactly("anna", "anton");
    assertThat(names(list("?username=an&role=USER&status=ACTIVE"))).containsExactly("anna");
  }

  // _ is a wildcard of LIKE and a character of a name; the filter reads it as the character.
  @Test
  void anUnderscoreFindsOnlyAnUnderscore() throws Exception {
    save("a_b", Role.USER);
    save("axb", Role.USER);

    assertThat(names(list("?username=a_b"))).containsExactly("a_b");
  }

  @Test
  void aPrefixInCapitalsFindsTheNameInLowerCase() throws Exception {
    assertThat(names(list("?username=FIRST"))).containsExactly(TestKeys.ADMIN_USERNAME);
  }

  private void save(String username, Role role) {
    users.save(Builders.aUser().username(username).role(role).build());
  }

  private static List<String> names(JsonNode page) {
    return page.get("content").valueStream().map(user -> user.get("username").asString()).toList();
  }

  private JsonNode list(String query) throws IOException, InterruptedException {
    HttpResponse<String> response =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + USERS + query))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString());
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }
}
