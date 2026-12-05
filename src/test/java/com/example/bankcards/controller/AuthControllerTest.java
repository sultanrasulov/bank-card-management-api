package com.example.bankcards.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.AccessToken;
import com.example.bankcards.security.Login;
import com.example.bankcards.security.WithSecurityChain;
import java.io.UnsupportedEncodingException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(AuthController.class)
@WithSecurityChain
@MockitoBean(types = {JwtDecoder.class, UserRepository.class})
@Tag("R4")
@Tag("R15")
class AuthControllerTest {

  private static final String LOGIN = "/api/v1/auth/login";
  private static final String PASSWORD = "the-password-of-anna";

  private final JsonMapper json = JsonMapper.builder().build();

  @Autowired private MockMvcTester mvc;
  @MockitoBean private Login login;

  @Test
  void aValidLoginAnswersTheToken() {
    given(login.logIn(new Username("anna"), new Password(PASSWORD), "127.0.0.1"))
        .willReturn(new AccessToken("the-token", Duration.ofMinutes(30)));

    MvcTestResult result = post("{\"username\":\"Anna\",\"password\":\"" + PASSWORD + "\"}");

    assertThat(result).hasStatusOk().hasContentType(MediaType.APPLICATION_JSON);
    JsonNode token = body(result);
    assertThat(token.propertyNames()).containsExactly("accessToken", "tokenType", "expiresIn");
    assertThat(token.get("accessToken").asString()).isEqualTo("the-token");
    assertThat(token.get("tokenType").asString()).isEqualTo("Bearer");
    assertThat(token.get("expiresIn").asLong()).isEqualTo(1800);
  }

  @Test
  void aRefusedLoginIsChallenged() {
    given(login.logIn(any(), any(), any())).willThrow(new BadCredentialsException("refused"));

    MvcTestResult result = post("{\"username\":\"anna\",\"password\":\"" + PASSWORD + "\"}");

    assertThat(result).hasStatus(401).hasHeader("WWW-Authenticate", "Bearer");
    assertThat(body(result).get("code").asString()).isEqualTo("auth.invalid_credentials");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"username\":\"anna\",\"password\":\"fourteen-chars\"} | password | password.invalid",
        "{\"username\":\"ab\",\"password\":\"" + PASSWORD + "\"} | username | username.invalid",
        "{\"username\":\"anna\"} | password | field.required",
        "{\"username\":null,\"password\":\"" + PASSWORD + "\"} | username | field.required"
      })
  void aBrokenFieldIsNamedWithTheCodeOfItsRule(String request, String field, String code) {
    MvcTestResult result = post(request);

    assertThat(result).hasStatus(400);
    JsonNode problem = body(result);
    assertThat(problem.get("code").asString()).isEqualTo("request.invalid");
    JsonNode errors = problem.get("errors");
    assertThat(errors.size()).isEqualTo(1);
    assertThat(errors.get(0).propertyNames()).containsExactly("field", "code", "detail");
    assertThat(errors.get(0).get("field").asString()).isEqualTo(field);
    assertThat(errors.get(0).get("code").asString()).isEqualTo(code);
  }

  @Test
  void everyBrokenFieldIsNamedAtOnceAndNoValueIsEchoed() {
    MvcTestResult result = post("{\"username\":\"a@b\",\"password\":\"short-secret\"}");

    assertThat(result).hasStatus(400);
    JsonNode errors = body(result).get("errors");
    List<String> codes = errors.valueStream().map(error -> error.get("code").asString()).toList();
    assertThat(codes).containsExactly("password.invalid", "username.invalid");
    assertThat(content(result)).doesNotContain("a@b", "short-secret");
  }

  private MvcTestResult post(String body) {
    return mvc.post().uri(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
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
