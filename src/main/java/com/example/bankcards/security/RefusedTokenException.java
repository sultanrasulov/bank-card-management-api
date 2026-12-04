package com.example.bankcards.security;

import com.example.bankcards.entity.UserId;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * A well-signed token refused for its user's state. It is an invalid token to the client, whatever
 * the reason, so the answer does not tell why.
 */
final class RefusedTokenException extends InvalidBearerTokenException {

  private static final long serialVersionUID = 1L;

  private final TokenRefusal reason;
  private final @Nullable UserId user;

  RefusedTokenException(TokenRefusal reason, @Nullable UserId user) {
    super("The token is refused");
    this.reason = reason;
    this.user = user;
  }

  TokenRefusal reason() {
    return reason;
  }

  /** The token's user, when the token names a valid identifier. */
  @Nullable UserId user() {
    return user;
  }
}
