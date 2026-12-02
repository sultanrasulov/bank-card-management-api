package com.example.bankcards.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error raised in Spring MVC into problem+json. Spring's own exceptions keep the status
 * Spring gives them and take the code of that status; anything unexpected is a 500.
 */
@RestControllerAdvice
final class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception exception, HttpServletRequest request) {
    ErrorCode code = ErrorCode.INTERNAL;
    Problems.log(log, code, code.status().value(), exception);
    return Problems.response(
        code, code.status().value(), request.getRequestURI(), HttpHeaders.EMPTY);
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
}
