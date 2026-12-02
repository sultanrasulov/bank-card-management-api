package com.example.bankcards.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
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

  // RFC 6750, section 3: a request without credentials is challenged with the scheme alone.
  private static final HttpHeaders BEARER_CHALLENGE = HttpHeaders.readOnlyHttpHeaders(challenge());

  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception exception, HttpServletRequest request) {
    return answer(ErrorCode.INTERNAL, exception, request, HttpHeaders.EMPTY);
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<Object> handleUnauthenticated(
      AuthenticationException exception, HttpServletRequest request) {
    return answer(ErrorCode.AUTH_UNAUTHENTICATED, exception, request, BEARER_CHALLENGE);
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

  private static HttpHeaders challenge() {
    HttpHeaders headers = new HttpHeaders();
    headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
    return headers;
  }
}
