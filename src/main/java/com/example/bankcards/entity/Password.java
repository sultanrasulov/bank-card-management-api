package com.example.bankcards.entity;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Objects;

/**
 * A password as a person types it, before it is hashed. One rule for every place a password enters:
 * at registration, at a reset, at login and at a change of one's own.
 */
public record Password(String value) {

  private static final int MIN_CHARACTERS = 15;
  // BCrypt reads 72 bytes and ignores the rest, so a longer password would not be what it seems.
  private static final int MAX_BYTES = 72;

  public Password {
    Objects.requireNonNull(value, "value");
    // A lone surrogate becomes '?' in UTF-8, so two different passwords would share one hash.
    if (!StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
      throw new DomainException(DomainCode.PASSWORD_INVALID);
    }
    // A letter typed composed or decomposed is one password.
    value = Normalizer.normalize(value, Normalizer.Form.NFKC);
    if (value.codePointCount(0, value.length()) < MIN_CHARACTERS
        || value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
      throw new DomainException(DomainCode.PASSWORD_INVALID);
    }
  }

  @Override
  public String toString() {
    return "Password[hidden]";
  }
}
