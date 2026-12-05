package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

import com.example.bankcards.Builders;
import com.example.bankcards.entity.DomainCode;
import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.PasswordFingerprint;
import com.example.bankcards.security.WithSecurityChain;
import com.example.bankcards.service.UserService;
import java.io.UnsupportedEncodingException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(AdminUserController.class)
@WithSecurityChain
@Tag("R7")
@Tag("R15")
class AdminUserControllerTest {

  private static final String USERS = "/api/v1/admin/users";
  private static final String TOKEN = "the-token-of-an-admin";
  private static final String PASSWORD = "the-password-of-anna";

  private final JsonMapper json = JsonMapper.builder().build();
  private final User admin = Builders.aUser().role(Role.ADMIN).build();
  private final User anna = Builders.aUser().username("anna").build();

  @Autowired private MockMvcTester mvc;
  @MockitoBean private UserService service;
  @MockitoBean private JwtDecoder decoder;
  @MockitoBean private UserRepository users;

  @BeforeEach
  void anAdminCalls() {
    given(decoder.decode(TOKEN))
        .willReturn(
            Jwt.withTokenValue(TOKEN)
                .header("alg", "HS256")
                .subject(admin.id().value().toString())
                .issuedAt(Builders.NOW.plusSeconds(1))
                .expiresAt(Builders.NOW.plusSeconds(1801))
                .claim(PasswordFingerprint.CLAIM, WithSecurityChain.Fingerprints.of(admin))
                .build());
    given(users.findById(admin.id())).willReturn(Optional.of(admin));
  }

  @Test
  void aRegistrationAnswersTheUserAndWhereToFindIt() {
    given(service.register(new Username("anna"), new Password(PASSWORD), Role.USER))
        .willReturn(anna);

    MvcTestResult result =
        register("{\"username\":\"Anna\",\"password\":\"" + PASSWORD + "\",\"role\":\"USER\"}");

    assertThat(result)
        .hasStatus(201)
        .hasContentType(MediaType.APPLICATION_JSON)
        .hasHeader(HttpHeaders.LOCATION, USERS + "/" + anna.id().value());
    assertUser(body(result));
    assertThat(content(result)).doesNotContain(PASSWORD);
  }

  @Test
  void aUserIsReadByIdentifier() {
    given(service.user(anna.id())).willReturn(anna);

    MvcTestResult result = read(anna.id().value().toString());

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    assertUser(body(result));
  }

  @Test
  void anUnknownUserIsNotFound() {
    UserId unknown = new UserId(UUID.randomUUID());
    given(service.user(unknown)).willThrow(new DomainException(DomainCode.USER_NOT_FOUND));

    MvcTestResult result = read(unknown.value().toString());

    assertThat(result).hasStatus(404);
    assertThat(body(result).get("code").asString()).isEqualTo("user.not_found");
  }

  @Test
  void theNilIdentifierIsNamedAsTheBrokenParameter() {
    MvcTestResult result = read("00000000-0000-0000-0000-000000000000");

    assertThat(result).hasStatus(400);
    JsonNode problem = body(result);
    assertThat(problem.get("code").asString()).isEqualTo("request.invalid");
    assertThat(problem.get("errors").size()).isOne();
    assertThat(problem.get("errors").get(0).get("field").asString()).isEqualTo("userId");
    assertThat(problem.get("errors").get(0).get("code").asString()).isEqualTo("identifier.invalid");
  }

  @Test
  void aStringThatIsNoIdentifierIsMalformed() {
    MvcTestResult result = read("not-a-uuid");

    assertThat(result).hasStatus(400);
    JsonNode problem = body(result);
    assertThat(problem.get("code").asString()).isEqualTo("request.malformed");
    assertThat(problem.get("detail").asString()).isEqualTo("The request could not be read");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"username\":\"ab\",\"password\":\""
            + PASSWORD
            + "\",\"role\":\"USER\"}"
            + " | username | username.invalid",
        "{\"username\":\"anna\",\"password\":\"fourteen-chars\",\"role\":\"USER\"}"
            + " | password | password.invalid",
        "{\"username\":\"anna\",\"password\":\"" + PASSWORD + "\"} | role | field.required"
      })
  void aBrokenFieldIsNamedWithTheCodeOfItsRule(String request, String field, String code) {
    MvcTestResult result = register(request);

    assertThat(result).hasStatus(400);
    JsonNode errors = body(result).get("errors");
    assertThat(errors.size()).isOne();
    assertThat(errors.get(0).get("field").asString()).isEqualTo(field);
    assertThat(errors.get(0).get("code").asString()).isEqualTo(code);
  }

  // A role is one of the names of the domain, in its exact case; anything else cannot be read.
  @ParameterizedTest
  @CsvSource({"SUPERUSER", "user", "0"})
  void aRoleThatIsNoNameOfARoleIsMalformed(String role) {
    MvcTestResult result =
        register(
            "{\"username\":\"anna\",\"password\":\"" + PASSWORD + "\",\"role\":\"" + role + "\"}");

    assertThat(result).hasStatus(400);
    assertThat(body(result).get("code").asString()).isEqualTo("request.malformed");
  }

  @Test
  void aRoleIsSetAndTheUserAnswered() {
    given(service.changeRole(admin.id(), anna.id(), Role.ADMIN)).willReturn(anna);

    MvcTestResult result = change("PUT", "/role", "{\"role\":\"ADMIN\"}");

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    assertUser(body(result));
  }

  @Test
  void aPasswordIsSetWithNoContent() {
    MvcTestResult result = change("PUT", "/password", "{\"password\":\"" + PASSWORD + "\"}");

    assertThat(result).hasStatus(204);
    assertThat(content(result)).isEmpty();
  }

  // The service refuses only for these arguments, so the refusal shows the caller and the password
  // reached it as the request gave them.
  @Test
  void theCallerAndThePasswordReachTheService() {
    willThrow(new DomainException(DomainCode.SELF_MODIFICATION))
        .given(service)
        .resetPassword(admin.id(), admin.id(), new Password(PASSWORD));

    MvcTestResult result =
        mvc.put()
            .uri(USERS + "/" + admin.id().value() + "/password")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"password\":\"" + PASSWORD + "\"}")
            .exchange();

    assertThat(result).hasStatus(409);
    assertThat(body(result).get("code").asString()).isEqualTo("user.self_modification");
    assertThat(content(result)).doesNotContain(PASSWORD);
  }

  @Test
  void aUserIsSuspendedAndTheUserAnswered() {
    given(service.suspend(admin.id(), anna.id())).willReturn(anna);

    MvcTestResult result = change("POST", "/suspend", null);

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    assertUser(body(result));
  }

  @Test
  void aUserIsReactivatedAndTheUserAnswered() {
    given(service.reactivate(anna.id())).willReturn(anna);

    MvcTestResult result = change("POST", "/reactivate", null);

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    assertUser(body(result));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "/role | {} | role | field.required",
        "/password | {} | password | field.required",
        "/password | {\"password\":\"fourteen-chars\"} | password | password.invalid"
      })
  void aBrokenFieldOfAChangeIsNamed(String action, String request, String field, String code) {
    MvcTestResult result = change("PUT", action, request);

    assertThat(result).hasStatus(400);
    JsonNode errors = body(result).get("errors");
    assertThat(errors.size()).isOne();
    assertThat(errors.get(0).get("field").asString()).isEqualTo(field);
    assertThat(errors.get(0).get("code").asString()).isEqualTo(code);
  }

  @ParameterizedTest
  @CsvSource({"SUPERUSER", "admin", "1"})
  void aRoleToSetThatIsNoNameOfARoleIsMalformed(String role) {
    MvcTestResult result = change("PUT", "/role", "{\"role\":\"" + role + "\"}");

    assertThat(result).hasStatus(400);
    assertThat(body(result).get("code").asString()).isEqualTo("request.malformed");
  }

  @Test
  void theListIsTheFirstPageOfTwentyByNameThenIdentifier() {
    PageRequest asked =
        PageRequest.of(0, 20, Sort.by(Sort.Order.asc("username"), Sort.Order.asc("id")));
    given(service.users(null, null, null, asked))
        .willReturn(new PageImpl<>(List.of(anna), asked, 21));

    MvcTestResult result = list("");

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    JsonNode page = body(result);
    assertThat(page.propertyNames()).containsExactly("content", "page");
    assertThat(page.get("content").size()).isOne();
    assertUser(page.get("content").get(0));
    assertThat(page.get("page").propertyNames())
        .containsExactly("number", "size", "totalElements", "totalPages");
    assertThat(page.at("/page/totalElements").asLong()).isEqualTo(21);
    assertThat(page.at("/page/totalPages").asInt()).isEqualTo(2);
  }

  @Test
  void theFiltersTheSortAndThePageAreRead() {
    PageRequest asked =
        PageRequest.of(
            2,
            5,
            Sort.by(
                Sort.Order.desc("registeredAt"), Sort.Order.asc("username"), Sort.Order.asc("id")));
    given(service.users(Role.ADMIN, UserStatus.SUSPENDED, new Username.Prefix("an"), asked))
        .willReturn(new PageImpl<>(List.of(), asked, 0));

    MvcTestResult result =
        list(
            "?role=ADMIN&status=SUSPENDED&username=AN&page=2&size=5"
                + "&sort=registeredAt,desc&sort=username");

    assertThat(result).hasStatusOk();
    assertThat(body(result).get("content").size()).isZero();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "sort=passwordHash | sort | field.out_of_range",
        "sort=username,sideways | sort | field.out_of_range",
        "size=101 | size | field.out_of_range",
        "size=0 | size | field.out_of_range",
        "page=-1 | page | field.out_of_range",
        "page=21474837 | page | field.out_of_range",
        "username=%C3%A4 | username | username.invalid"
      })
  void aParameterOutOfItsRangeIsNamed(String query, String field, String code) {
    MvcTestResult result = list("?" + query);

    assertThat(result).hasStatus(400);
    JsonNode problem = body(result);
    assertThat(problem.get("code").asString()).isEqualTo("request.invalid");
    assertThat(problem.get("errors").size()).isOne();
    assertThat(problem.at("/errors/0/field").asString()).isEqualTo(field);
    assertThat(problem.at("/errors/0/code").asString()).isEqualTo(code);
  }

  @ParameterizedTest
  @CsvSource({"role=admin", "status=GONE", "page=abc", "size=1.5"})
  void aParameterThatCannotBeReadIsMalformed(String query) {
    MvcTestResult result = list("?" + query);

    assertThat(result).hasStatus(400);
    assertThat(body(result).get("code").asString()).isEqualTo("request.malformed");
  }

  private MvcTestResult list(String query) {
    return mvc.get()
        .uri(USERS + query)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
        .exchange();
  }

  private MvcTestResult change(String method, String action, @Nullable String body) {
    MockMvcTester.MockMvcRequestBuilder request =
        mvc.method(HttpMethod.valueOf(method))
            .uri(USERS + "/" + anna.id().value() + action)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN);
    if (body != null) {
      request = request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
    return request.exchange();
  }

  private void assertUser(JsonNode user) {
    assertThat(user.propertyNames())
        .containsExactly("id", "username", "role", "status", "registeredAt");
    assertThat(user.get("id").asString()).isEqualTo(anna.id().value().toString());
    assertThat(user.get("username").asString()).isEqualTo("anna");
    assertThat(user.get("role").asString()).isEqualTo("USER");
    assertThat(user.get("status").asString()).isEqualTo("ACTIVE");
    assertThat(user.get("registeredAt").asString()).isEqualTo("2026-12-03T10:15:30.123456Z");
  }

  private MvcTestResult register(String body) {
    return mvc.post()
        .uri(USERS)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private MvcTestResult read(String id) {
    return mvc.get()
        .uri(USERS + "/" + id)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN)
        .exchange();
  }

  private JsonNode body(MvcTestResult result) {
    return json.readTree(content(result));
  }

  private static String content(MvcTestResult result) {
    try {
      return result.getResponse().getContentAsString();
    } catch (UnsupportedEncodingException e) {
      throw new AssertionError(e);
    }
  }
}
