package com.example.bankcards.security;

import com.example.bankcards.entity.UserId;
import java.io.Serial;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.BadCredentialsException;

/**
 * A login that failed, whatever the reason: the client learns nothing more. The audit log learns
 * the user when the username named one.
 */
final class FailedLoginException extends BadCredentialsException {

  @Serial private static final long serialVersionUID = 1L;

  private final @Nullable UserId user;

  FailedLoginException(@Nullable UserId user) {
    super("The login failed");
    this.user = user;
  }

  @Nullable UserId user() {
    return user;
  }
}
