package com.example.bankcards.security;

import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** An attempt the throttle refuses, answered 429 with the seconds to wait in Retry-After. */
public final class TooManyAttemptsException extends ErrorResponseException {

  private static final long serialVersionUID = 1L;

  private final String reason;

  TooManyAttemptsException(Duration retryAfter, String reason) {
    super(HttpStatus.TOO_MANY_REQUESTS);
    this.reason = reason;
    getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter.toSeconds()));
  }

  /**
   * The key that refused: {@code pair}, a username from one address, or {@code address}, an address
   * across usernames.
   */
  String reason() {
    return reason;
  }
}
