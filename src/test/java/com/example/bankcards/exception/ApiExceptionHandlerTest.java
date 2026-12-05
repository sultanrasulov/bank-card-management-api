package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import com.example.bankcards.entity.DomainCode;
import com.example.bankcards.entity.DomainException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.MethodParameter;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.server.ContentTooLargeException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {

  private static final String PATH = "/api/v1/cards/secret-value";

  private final ApiExceptionHandler handler = new ApiExceptionHandler();
  private final MockHttpServletRequest request = new MockHttpServletRequest("DELETE", PATH);

  @Test
  void anUnexpectedExceptionIsAnInternalProblemLoggedWithItsCause(CapturedOutput output) {
    ResponseEntity<Object> response =
        handler.handleUnexpected(new IllegalStateException("cause-text"), request);

    assertThat(problem(response, 500, "internal").getDetail()).doesNotContain("cause-text");
    assertThat(output.getOut()).contains("Answered 500 internal").contains("cause-text");
  }

  @Test
  void aDomainErrorAnswersTheStatusOfItsCategoryWithItsCode() {
    assertThat(
            problem(
                    handler.handleDomain(new DomainException(DomainCode.USER_NOT_FOUND), request),
                    404,
                    "user.not_found")
                .getDetail())
        .isEqualTo("The user does not exist");
    problem(
        handler.handleDomain(new DomainException(DomainCode.DUPLICATE_USERNAME), request),
        409,
        "user.duplicate_username");
  }

  // A field's rule is checked by the controller, which names the field; one that reaches the
  // boundary unnamed was never checked there.
  @Test
  void aDomainErrorOfAFieldIsADefect(CapturedOutput output) {
    ResponseEntity<Object> response =
        handler.handleDomain(new DomainException(DomainCode.IDENTIFIER_INVALID), request);

    problem(response, 500, "internal");
    assertThat(output.getOut()).contains("Answered 500 internal");
  }

  // A stale version, a lock not granted in time and a deadlock arrive as different subclasses; each
  // answers alike, since the request may be retried.
  @Test
  void aConcurrentChangeAnswersThatTheRequestMayBeRetried() {
    List<ConcurrencyFailureException> races =
        List.of(
            new ObjectOptimisticLockingFailureException(Object.class, "an-identifier"),
            new PessimisticLockingFailureException("a deadlock"),
            new CannotAcquireLockException("a lock timeout"));

    for (ConcurrencyFailureException race : races) {
      assertThat(
              problem(
                      handler.handleConcurrentModification(race, request),
                      409,
                      "request.concurrent_modification")
                  .getDetail())
          .isEqualTo("Another request changed the same resource first; the request may be retried");
    }
  }

  @Test
  void aBrokenUniqueNameAnswersItsCode() {
    problem(
        handler.handleConstraint(violation("uq_users_username"), request),
        409,
        "user.duplicate_username");
  }

  @Test
  void aBrokenConstraintOutsideTheMappingIsADefect(CapturedOutput output) {
    problem(handler.handleConstraint(violation("ck_users_username"), request), 500, "internal");
    assertThat(output.getOut()).contains("Answered 500 internal");
  }

  // A constraint on a whole record would leave the client an empty list of broken fields.
  @Test
  void aBrokenRuleThatNamesNoFieldIsADefect() throws Exception {
    BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "loginRequest");
    result.addError(new ObjectError("loginRequest", "A rule of the whole record"));
    MethodArgumentNotValidException exception =
        new MethodArgumentNotValidException(
            new MethodParameter(String.class.getMethod("valueOf", Object.class), 0), result);

    assertThatIllegalStateException()
        .isThrownBy(() ->
            handler.handleException(
                exception, new ServletWebRequest(request, new MockHttpServletResponse())))
        .withMessageContaining("loginRequest");
  }

  // A query parameter that cannot be read as its type, such as page=abc, is no broken rule of a
  // value but a value of the wrong type, as a JSON number for an amount is.
  @Test
  void aValueOfTheWrongTypeIsMalformed() throws Exception {
    BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "listRequest");
    result.addError(
        new FieldError(
            "listRequest", "page", "abc", true, new String[] {"typeMismatch"}, null, null));
    MethodArgumentNotValidException exception =
        new MethodArgumentNotValidException(
            new MethodParameter(String.class.getMethod("valueOf", Object.class), 0), result);

    ResponseEntity<Object> response =
        handler.handleException(
            exception, new ServletWebRequest(request, new MockHttpServletResponse()));

    ProblemDetail problem = problem(response, 400, "request.malformed");
    assertThat(problem.getProperties()).doesNotContainKey("errors");
  }

  @Test
  void springsOwnExceptionTakesTheCodeOfItsStatusAndNotItsMessage() throws Exception {
    ResponseEntity<Object> response =
        handler.handleException(
            new NoResourceFoundException(HttpMethod.GET, PATH, "secret"),
            new ServletWebRequest(request, new MockHttpServletResponse()));

    assertThat(problem(response, 404, "request.not_found").getDetail())
        .doesNotContain("secret-value");
  }

  @Test
  void aRejectedMethodKeepsTheAllowHeaderAndLogsNoWarning(CapturedOutput output) throws Exception {
    ResponseEntity<Object> response =
        handler.handleException(
            new HttpRequestMethodNotSupportedException("DELETE", Set.of("GET")),
            new ServletWebRequest(request, new MockHttpServletResponse()));

    problem(response, 405, "request.method_not_allowed");
    assertThat(Objects.requireNonNull(response).getHeaders().getFirst(HttpHeaders.ALLOW))
        .isEqualTo("GET");
    assertThat(output.getOut()).doesNotContain("WARN");
  }

  @Test
  void anUnauthenticatedCallerIsChallengedForABearerToken() {
    ResponseEntity<Object> response =
        handler.handleUnauthenticated(
            new InsufficientAuthenticationException("secret-value"), request);

    problem(response, 401, "auth.unauthenticated");
    assertThat(Objects.requireNonNull(response).getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
        .isEqualTo("Bearer");
  }

  // The description of the library's exception would tell why the token failed; it never leaves.
  @Test
  void aCallerWhoseTokenIsRefusedIsChallengedWithInvalidToken() {
    ResponseEntity<Object> response =
        handler.handleUnauthenticated(new InvalidBearerTokenException("secret-value"), request);

    assertThat(problem(response, 401, "auth.unauthenticated").getDetail())
        .doesNotContain("secret-value");
    assertThat(Objects.requireNonNull(response).getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
        .isEqualTo("Bearer error=\"invalid_token\"");
  }

  @Test
  void aDeniedCallerIsForbidden() {
    ResponseEntity<Object> response =
        handler.handleForbidden(new AccessDeniedException("secret-value"), request);

    assertThat(problem(response, 403, "auth.forbidden").getDetail()).doesNotContain("secret-value");
  }

  @Test
  void aRequestTheFirewallRejectsIsMalformed() {
    ResponseEntity<Object> response =
        handler.handleRejected(new RequestRejectedException("secret-value"), request);

    assertThat(problem(response, 400, "request.malformed").getDetail())
        .doesNotContain("secret-value");
  }

  @Test
  void aBodyCutAtItsLimitIsTooLarge() throws Exception {
    ResponseEntity<Object> response =
        handler.handleException(
            new ContentTooLargeException(null),
            new ServletWebRequest(request, new MockHttpServletResponse()));

    problem(response, 413, "request.too_large");
  }

  private static ProblemDetail problem(
      @Nullable ResponseEntity<Object> response, int status, String code) {
    ResponseEntity<Object> answered = Objects.requireNonNull(response, "no response");
    assertThat(answered.getStatusCode().value()).isEqualTo(status);
    Object body = Objects.requireNonNull(answered.getBody(), "no body");
    assertThat(body).isInstanceOf(ProblemDetail.class);
    ProblemDetail problem = (ProblemDetail) body;
    assertThat(problem.getProperties()).containsEntry("code", code);
    assertThat(problem.getInstance()).hasToString(PATH);
    return problem;
  }

  private static DataIntegrityViolationException violation(String constraint) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new PSQLException(new ServerErrorMessage("SERROR\0C23505\0n" + constraint + "\0")));
  }
}
