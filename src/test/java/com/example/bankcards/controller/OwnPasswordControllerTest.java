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
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.AttemptThrottle;
import com.example.bankcards.security.PasswordFingerprint;
import com.example.bankcards.security.WithSecurityChain;
import com.example.bankcards.service.UserService;
import java.io.UnsupportedEncodingException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(OwnPasswordController.class)
@WithSecurityChain
@Tag("R4")
@Tag("R15")
@Tag("R16")
class OwnPasswordControllerTest {

  private static final String PATH = "/api/v1/me/password";
  private static final String CURRENT = "the-current-password-of-anna";
  private static final String NEXT = "the-next-password-of-anna";

  private final JsonMapper json = JsonMapper.builder().build();
  private final User anna = Builders.aUser().username("anna").build();
  private final User admin = Builders.aUser().role(Role.ADMIN).build();

  @Autowired private MockMvcTester mvc;
  @MockitoBean private UserService service;
  @MockitoBean private AttemptThrottle throttle;
  @MockitoBean private JwtDecoder decoder;
  @MockitoBean private UserRepository users;

  @BeforeEach
  void tokensOfACardholderAndAnAdmin() {
    for (User user : new User[] {anna, admin}) {
      String token = tokenOf(user);
      given(decoder.decode(token))
          .willReturn(
              Jwt.withTokenValue(token)
                  .header("alg", "HS256")
                  .subject(user.id().value().toString())
                  .issuedAt(Builders.NOW.plusSeconds(1))
                  .expiresAt(Builders.NOW.plusSeconds(1801))
                  .claim(PasswordFingerprint.CLAIM, WithSecurityChain.Fingerprints.of(user))
                  .build());
      given(users.findById(user.id())).willReturn(Optional.of(user));
    }
  }

  @Test
  void aChangeAnswersNoContent() {
    MvcTestResult result = change(anna, body(CURRENT, NEXT));

    assertThat(result).hasStatus(204);
    assertThat(content(result)).isEmpty();
  }

  // The service refuses only for these arguments, so the refusal shows that the caller and both
  // passwords reached it as the request gave them.
  @Test
  void theCallerAndBothPasswordsReachTheService() {
    willThrow(new DomainException(DomainCode.WRONG_CURRENT_PASSWORD))
        .given(service)
        .changeOwnPassword(anna.id(), new Password(CURRENT), new Password(NEXT));

    MvcTestResult result = change(anna, body(CURRENT, NEXT));

    assertThat(result).hasStatus(400);
    JsonNode problem = body(result);
    assertThat(problem.get("code").asString()).isEqualTo("auth.wrong_current_password");
    assertThat(content(result)).doesNotContain(CURRENT, NEXT);
  }

  @Test
  void anAdminChangesTheirOwnPasswordHere() {
    assertThat(change(admin, body(CURRENT, NEXT))).hasStatus(204);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"newPassword\":\"" + NEXT + "\"} | currentPassword | field.required",
        "{\"currentPassword\":\"" + CURRENT + "\"} | newPassword | field.required",
        "{\"currentPassword\":\"fourteen-chars\",\"newPassword\":\""
            + NEXT
            + "\"} | currentPassword | password.invalid",
        "{\"currentPassword\":\""
            + CURRENT
            + "\",\"newPassword\":\"fourteen-chars\"} | newPassword | password.invalid"
      })
  void aBrokenFieldIsNamedWithTheCodeOfItsRule(String request, String field, String code) {
    MvcTestResult result = change(anna, request);

    assertThat(result).hasStatus(400);
    JsonNode errors = body(result).get("errors");
    assertThat(errors.size()).isOne();
    assertThat(errors.get(0).get("field").asString()).isEqualTo(field);
    assertThat(errors.get(0).get("code").asString()).isEqualTo(code);
  }

  @Test
  void theOwnPasswordIsNeverRead() {
    MvcTestResult result =
        mvc.get().uri(PATH).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenOf(anna)).exchange();

    assertThat(result).hasStatus(405);
    assertThat(body(result).get("code").asString()).isEqualTo("request.method_not_allowed");
  }

  private MvcTestResult change(User caller, String body) {
    return mvc.put()
        .uri(PATH)
        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenOf(caller))
        .contentType(MediaType.APPLICATION_JSON)
        .content(body)
        .exchange();
  }

  private String body(String current, String next) {
    return json.writeValueAsString(
        json.createObjectNode().put("currentPassword", current).put("newPassword", next));
  }

  private static String tokenOf(User user) {
    return "the-token-of-" + user.username().value();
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
