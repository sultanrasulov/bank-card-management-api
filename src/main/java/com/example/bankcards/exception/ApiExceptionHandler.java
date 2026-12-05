package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import com.example.bankcards.entity.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error raised in Spring MVC into problem+json. Spring's own exceptions keep the status
 * Spring gives them and take the code of that status; anything unexpected is a 500. Spring
 * Security's refusals arrive here too, handed over by the filter chain.
 */
@RestControllerAdvice
final class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  // Every 401 is challenged (RFC 9110, section 15.5.2): a request without a token with the scheme
  // alone, one whose token was refused with invalid_token (RFC 6750, section 3.1). No description
  // follows, so the answer does not tell why; the audit log does.
  private static final HttpHeaders BEARER_CHALLENGE = challenge("Bearer");
  private static final HttpHeaders INVALID_TOKEN_CHALLENGE =
      challenge("Bearer error=\"" + OAuth2ErrorCodes.INVALID_TOKEN + "\"");

  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception exception, HttpServletRequest request) {
    return answer(ErrorCode.INTERNAL, exception, request, HttpHeaders.EMPTY);
  }

  @ExceptionHandler(DomainException.class)
  ResponseEntity<Object> handleDomain(DomainException exception, HttpServletRequest request) {
    return answer(exception.code(), exception, request);
  }

  // A unique index refuses the second of two requests that both passed the service's check.
  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<Object> handleConstraint(
      DataIntegrityViolationException exception, HttpServletRequest request) {
    DomainCode code = ConstraintTranslator.translate(exception);
    return code == null ? handleUnexpected(exception, request) : answer(code, exception, request);
  }

  // A stale version, a lock not granted in time or a deadlock: another request changed the same
  // rows first. Hibernate picks among the subclasses by the transaction's state, so the parent.
  @ExceptionHandler(ConcurrencyFailureException.class)
  ResponseEntity<Object> handleConcurrentModification(
      ConcurrencyFailureException exception, HttpServletRequest request) {
    return answer(ErrorCode.REQUEST_CONCURRENT_MODIFICATION, exception, request, HttpHeaders.EMPTY);
  }

  // Login alone raises it: the chain refuses with exceptions of its own.
  @ExceptionHandler(BadCredentialsException.class)
  ResponseEntity<Object> handleFailedLogin(
      BadCredentialsException exception, HttpServletRequest request) {
    return answer(ErrorCode.AUTH_INVALID_CREDENTIALS, exception, request, BEARER_CHALLENGE);
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<Object> handleUnauthenticated(
      AuthenticationException exception, HttpServletRequest request) {
    HttpHeaders challenge =
        exception instanceof OAuth2AuthenticationException refused
                && OAuth2ErrorCodes.INVALID_TOKEN.equals(refused.getError().getErrorCode())
            ? INVALID_TOKEN_CHALLENGE
            : BEARER_CHALLENGE;
    return answer(ErrorCode.AUTH_UNAUTHENTICATED, exception, request, challenge);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<Object> handleForbidden(
      AccessDeniedException exception, HttpServletRequest request) {
    return answer(ErrorCode.AUTH_FORBIDDEN, exception, request, HttpHeaders.EMPTY);
  }

  // The firewall refuses a URL it cannot trust, such as one with an encoded line break.
  @ExceptionHandler(RequestRejectedException.class)
  ResponseEntity<Object> handleRejected(
      RequestRejectedException exception, HttpServletRequest request) {
    return answer(ErrorCode.REQUEST_MALFORMED, exception, request, HttpHeaders.EMPTY);
  }

  // Each broken field is named with the code of its rule, never with the value it was sent.
  @Override
  protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    if (!(request instanceof ServletWebRequest servlet)) {
      return super.handleMethodArgumentNotValid(exception, headers, status, request);
    }
    // Every constraint of the API's records belongs to a field, so a client is told which one.
    if (exception.getBindingResult().hasGlobalErrors()) {
      throw new IllegalStateException(
          "A constraint of " + exception.getObjectName() + " names no field");
    }
    // A value that cannot be read as its type, such as page=abc, breaks no rule: it is unreadable.
    if (exception.getBindingResult().getFieldErrors().stream()
        .anyMatch(FieldError::isBindingFailure)) {
      return answer(
          ErrorCode.REQUEST_MALFORMED, exception, servlet.getRequest(), HttpHeaders.EMPTY);
    }
    List<FieldProblem> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .map(ApiExceptionHandler::fieldProblem)
            .toList();
    return invalid(errors, exception, servlet);
  }

  private static ResponseEntity<Object> invalid(
      List<FieldProblem> errors, Exception exception, ServletWebRequest servlet) {
    List<FieldProblem> sorted =
        errors.stream()
            .sorted(Comparator.comparing(FieldProblem::field).thenComparing(FieldProblem::code))
            .toList();
    ErrorCode code = ErrorCode.REQUEST_INVALID;
    Problems.log(log, code, code.status().value(), exception);
    return Problems.invalid(servlet.getRequest().getRequestURI(), sorted);
  }

  // A broken rule of a parameter, such as the nil identifier in a path, names the parameter.
  @Override
  protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    if (!(request instanceof ServletWebRequest servlet)) {
      return super.handleHandlerMethodValidationException(exception, headers, status, request);
    }
    List<FieldProblem> errors = new ArrayList<>();
    for (ParameterValidationResult result : exception.getParameterValidationResults()) {
      if (result instanceof ParameterErrors bean) {
        if (bean.hasGlobalErrors()) {
          throw new IllegalStateException(
              "A constraint of " + bean.getObjectName() + " names no field");
        }
        bean.getFieldErrors().forEach(error -> errors.add(fieldProblem(error)));
      } else {
        String name = parameterName(result.getMethodParameter());
        result
            .getResolvableErrors()
            .forEach(error -> errors.add(fieldProblem(name, constraint(error))));
      }
    }
    return invalid(errors, exception, servlet);
  }

  // Spring writes a rejected method at WARN; a 4xx is an expected answer, logged at DEBUG.
  @Override
  protected @Nullable ResponseEntity<Object> handleHttpRequestMethodNotSupported(
      HttpRequestMethodNotSupportedException exception,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    return handleExceptionInternal(exception, null, headers, status, request);
  }

  // Spring's detail quotes the exception's message, which may hold a value the client sent; the
  // document is written from the code instead, and Spring's headers, such as Allow, are kept.
  @Override
  protected @Nullable ResponseEntity<Object> handleExceptionInternal(
      Exception exception,
      @Nullable Object body,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    if (!(request instanceof ServletWebRequest servlet)) {
      return super.handleExceptionInternal(exception, body, headers, status, request);
    }
    if (servlet.getResponse() != null && servlet.getResponse().isCommitted()) {
      return null;
    }
    ErrorCode code = ErrorCode.forStatus(status.value());
    Problems.log(log, code, status.value(), exception);
    return Problems.response(code, status.value(), servlet.getRequest().getRequestURI(), headers);
  }

  private static ResponseEntity<Object> answer(
      ErrorCode code, Exception exception, HttpServletRequest request, HttpHeaders headers) {
    int status = code.status().value();
    Problems.log(log, code, status, exception);
    return Problems.response(code, status, request.getRequestURI(), headers);
  }

  // A field's code belongs to request.invalid, which the controller's checks answer with the
  // field's name; one that reaches here was never checked there, so it is a defect.
  private static ResponseEntity<Object> answer(
      DomainCode code, Exception exception, HttpServletRequest request) {
    if (ErrorCatalog.fieldCodes().contains(code.code())) {
      return answer(ErrorCode.INTERNAL, exception, request, HttpHeaders.EMPTY);
    }
    int status = DomainCodes.status(code.category()).value();
    Problems.log(log, code.code(), status, exception);
    return Problems.domain(code, status, request.getRequestURI());
  }

  private static FieldProblem fieldProblem(FieldError error) {
    return fieldProblem(error.getField(), Objects.requireNonNull(error.getCode(), "a constraint"));
  }

  private static FieldProblem fieldProblem(String field, String constraint) {
    FieldCodes.FieldCode code = FieldCodes.of(constraint);
    if (code == null) {
      throw new IllegalStateException("The constraint " + constraint + " has no field code");
    }
    return new FieldProblem(field, code.code(), code.detail());
  }

  // The name the client wrote: a path variable's own, else the parameter's.
  private static String parameterName(MethodParameter parameter) {
    PathVariable variable = parameter.getParameterAnnotation(PathVariable.class);
    if (variable != null && !variable.name().isEmpty()) {
      return variable.name();
    }
    return Objects.requireNonNull(parameter.getParameterName(), "a compiled parameter name");
  }

  // Spring lists a broken rule's codes from the most specific to the constraint's bare name.
  private static String constraint(MessageSourceResolvable error) {
    String[] codes = error.getCodes();
    if (codes == null || codes.length == 0) {
      throw new IllegalStateException("A broken rule of a parameter names no constraint");
    }
    return codes[codes.length - 1];
  }

  private static HttpHeaders challenge(String value) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.WWW_AUTHENTICATE, value);
    return HttpHeaders.readOnlyHttpHeaders(headers);
  }
}
