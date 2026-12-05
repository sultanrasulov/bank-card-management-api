package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;

/** Builds and logs the one problem+json document every error leaves as (RFC 9457). */
final class Problems {

  // The request id is read where the request's filter put it for every line of the request, so the
  // document and the log name the same id.
  private static final String REQUEST_ID = "http.request.id";
  private static final URI BLANK = URI.create("about:blank");

  private Problems() {}

  /**
   * The document for a code. The status is the code's own, or, for a response that keeps the
   * container's status, that status.
   */
  static ResponseEntity<Object> response(
      ErrorCode code, int status, String path, HttpHeaders headers) {
    return response(code, status, path, headers, List.of());
  }

  /** The document of a domain error, with the status of its category. */
  static ResponseEntity<Object> domain(DomainCode code, int status, String path) {
    return response(
        code.code(), DomainCodes.detail(code), status, path, HttpHeaders.EMPTY, List.of());
  }

  /** The document of {@code request.invalid}, which alone names the broken fields. */
  static ResponseEntity<Object> invalid(String path, List<FieldProblem> errors) {
    ErrorCode code = ErrorCode.REQUEST_INVALID;
    return response(code, code.status().value(), path, HttpHeaders.EMPTY, errors);
  }

  private static ResponseEntity<Object> response(
      ErrorCode code, int status, String path, HttpHeaders headers, List<FieldProblem> errors) {
    return response(code.code(), code.detail(), status, path, headers, errors);
  }

  private static ResponseEntity<Object> response(
      String code,
      String detail,
      int status,
      String path,
      HttpHeaders headers,
      List<FieldProblem> errors) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), detail);
    // Spring leaves the type out, which RFC 9457 reads as about:blank; the document states it.
    problem.setType(BLANK);
    URI instance = instance(path);
    if (instance != null) {
      problem.setInstance(instance);
    }
    problem.setProperty("code", code);
    if (!errors.isEmpty()) {
      problem.setProperty("errors", errors);
    }
    String requestId = MDC.get(REQUEST_ID);
    if (requestId != null) {
      problem.setProperty("requestId", requestId);
    }
    return ResponseEntity.status(status).headers(headers).body(problem);
  }

  /**
   * A 4xx is an expected answer and logs only its code; a 5xx is a defect, logged once, here, with
   * its cause.
   */
  static void log(Logger log, ErrorCode code, int status, @Nullable Throwable cause) {
    log(log, code.code(), status, cause);
  }

  static void log(Logger log, String code, int status, @Nullable Throwable cause) {
    if (status >= 500) {
      log.atError().setCause(cause).log("Answered {} {}", status, code);
    } else {
      log.debug("Answered {} {}", status, code);
    }
  }

  // The path as the container received it, still percent-encoded; a path that is no valid URI
  // reference is left out rather than failing the error's own answer.
  private static @Nullable URI instance(String path) {
    try {
      return URI.create(path);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
