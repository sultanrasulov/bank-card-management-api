package com.example.bankcards.security;

import java.util.Locale;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** Why a presented token was refused, as the audit log records it. The client is never told. */
enum TokenRefusal {
  /** Malformed, forged, signed otherwise, or wrong in a claim. */
  INVALID,
  /** Valid in every other way, but past its expiry. */
  EXPIRED,
  /** Issued before its user's password was last set. */
  REVOKED,
  /** Its user is suspended. */
  SUSPENDED,
  /** Its user does not exist. */
  UNKNOWN_USER;

  /** The reason as the audit log writes it. */
  String code() {
    return name().toLowerCase(Locale.ROOT);
  }

  /**
   * The reason of a failure to authenticate a token. Only an expiry is told apart among the
   * decoder's failures, and only when it is the token's one fault.
   */
  static TokenRefusal of(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof RefusedTokenException refused) {
        return refused.reason();
      }
      if (cause instanceof JwtValidationException validation) {
        return validation.getErrors().stream().allMatch(TokenRefusal::isExpiry) ? EXPIRED : INVALID;
      }
    }
    return INVALID;
  }

  private static boolean isExpiry(OAuth2Error error) {
    return error.getDescription() != null
        && error.getDescription().equals(TokenCodecs.EXPIRED.getDescription());
  }
}
