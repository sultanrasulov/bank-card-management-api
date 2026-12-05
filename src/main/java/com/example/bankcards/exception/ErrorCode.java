package com.example.bankcards.exception;

import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * The catalog of error codes: the stable code a client reads, the status it answers, and the detail
 * written for people. A detail is written from its code, never from an exception's message, which
 * may quote a value the client sent.
 */
public enum ErrorCode {
  REQUEST_MALFORMED("request.malformed", HttpStatus.BAD_REQUEST, "The request could not be read"),
  REQUEST_INVALID(
      "request.invalid", HttpStatus.BAD_REQUEST, "The request has values that break their rules"),
  FIELD_REQUIRED("field.required", HttpStatus.BAD_REQUEST, "is required"),
  FIELD_OUT_OF_RANGE(
      "field.out_of_range", HttpStatus.BAD_REQUEST, "is outside the values the list accepts"),
  REQUEST_NOT_FOUND("request.not_found", HttpStatus.NOT_FOUND, "No endpoint has this path"),
  REQUEST_METHOD_NOT_ALLOWED(
      "request.method_not_allowed",
      HttpStatus.METHOD_NOT_ALLOWED,
      "This path does not accept the request's method"),
  REQUEST_NOT_ACCEPTABLE(
      "request.not_acceptable",
      HttpStatus.NOT_ACCEPTABLE,
      "The response is available only as JSON"),
  REQUEST_UNSUPPORTED_MEDIA_TYPE(
      "request.unsupported_media_type",
      HttpStatus.UNSUPPORTED_MEDIA_TYPE,
      "The request body must be JSON"),
  REQUEST_CONCURRENT_MODIFICATION(
      "request.concurrent_modification",
      HttpStatus.CONFLICT,
      "Another request changed the same resource first; the request may be retried"),
  REQUEST_TOO_LARGE(
      "request.too_large", HttpStatus.CONTENT_TOO_LARGE, "The request body is too large"),
  AUTH_INVALID_CREDENTIALS(
      "auth.invalid_credentials", HttpStatus.UNAUTHORIZED, "The username or the password is wrong"),
  AUTH_UNAUTHENTICATED(
      "auth.unauthenticated", HttpStatus.UNAUTHORIZED, "A valid access token is required"),
  AUTH_FORBIDDEN("auth.forbidden", HttpStatus.FORBIDDEN, "The caller's role has no access here"),
  AUTH_TOO_MANY_ATTEMPTS(
      "auth.too_many_attempts",
      HttpStatus.TOO_MANY_REQUESTS,
      "Too many attempts; try again after the seconds in Retry-After"),
  INTERNAL("internal", HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");

  // The code that answers a status when nothing more is known about the error, as on the
  // container's error page.
  private static final Map<Integer, ErrorCode> BY_STATUS =
      Map.of(
          400, REQUEST_MALFORMED,
          401, AUTH_UNAUTHENTICATED,
          403, AUTH_FORBIDDEN,
          404, REQUEST_NOT_FOUND,
          405, REQUEST_METHOD_NOT_ALLOWED,
          406, REQUEST_NOT_ACCEPTABLE,
          413, REQUEST_TOO_LARGE,
          415, REQUEST_UNSUPPORTED_MEDIA_TYPE,
          429, AUTH_TOO_MANY_ATTEMPTS);

  private final String code;
  private final HttpStatus status;
  private final String detail;

  ErrorCode(String code, HttpStatus status, String detail) {
    this.code = code;
    this.status = status;
    this.detail = detail;
  }

  /** The default code of a status; a 5xx or a status without a default is {@link #INTERNAL}. */
  static ErrorCode forStatus(int status) {
    return BY_STATUS.getOrDefault(status, INTERNAL);
  }

  public String code() {
    return code;
  }

  HttpStatus status() {
    return status;
  }

  String detail() {
    return detail;
  }
}
