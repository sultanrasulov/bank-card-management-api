package com.example.bankcards.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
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
    List<FieldProblem> errors =
        exception.getBindingResult().getFieldErrors().stream()
            .map(ApiExceptionHandler::fieldProblem)
            .sorted(Comparator.comparing(FieldProblem::field).thenComparing(FieldProblem::code))
            .toList();
    ErrorCode code = ErrorCode.REQUEST_INVALID;
    Problems.log(log, code, code.status().value(), exception);
    return Problems.invalid(servlet.getRequest().getRequestURI(), errors);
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

  private static FieldProblem fieldProblem(FieldError error) {
    String constraint = Objects.requireNonNull(error.getCode(), "a constraint");
    FieldCodes.FieldCode code = FieldCodes.of(constraint);
    if (code == null) {
      throw new IllegalStateException("The constraint " + constraint + " has no field code");
    }
    return new FieldProblem(error.getField(), code.code(), code.detail());
  }

  private static HttpHeaders challenge(String value) {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.WWW_AUTHENTICATE, value);
    return HttpHeaders.readOnlyHttpHeaders(headers);
  }
}
