package com.example.bankcards.config;

import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.validation.FieldError;

/** Reads a refused start the way an operator reads it: each broken setting with its message. */
final class BindingErrors {

  private BindingErrors() {}

  /** Each refusal of the start as "field: message", from the binder's structured report. */
  static List<String> of(AssertableApplicationContext context) {
    for (Throwable cause = context.getStartupFailure(); cause != null; cause = cause.getCause()) {
      if (cause instanceof BindValidationException validation) {
        return validation.getValidationErrors().getAllErrors().stream()
            .map(error ->
                (error instanceof FieldError field ? field.getField() : error.getObjectName())
                    + ": "
                    + error.getDefaultMessage())
            .toList();
      }
    }
    throw new AssertionError(
        "The start did not fail on validation: " + context.getStartupFailure());
  }

  /** A valid key whose 32 bytes all equal the seed, so two seeds give two different keys. */
  static String key(int seed) {
    byte[] key = new byte[32];
    Arrays.fill(key, (byte) seed);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(key);
  }

  /** The valid settings every start needs, but for those a test sets itself. */
  static String[] validKeys() {
    return new String[] {
      "bank.card.encryption-key=" + key(1),
      "bank.card.hash-key=" + key(2),
      "bank.token.signing-key=" + key(3),
      "bank.token.ttl=30m",
      "bank.password.bcrypt-cost=12"
    };
  }
}
