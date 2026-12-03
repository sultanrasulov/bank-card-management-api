package com.example.bankcards.entity;

import java.util.Objects;

/**
 * A password as the security adapter's encoder stored it. The domain never hashes or compares a
 * password.
 */
public record PasswordHash(String value) {

  public PasswordHash {
    Objects.requireNonNull(value, "value");
    if (value.isBlank()) {
      throw new IllegalArgumentException("A password hash is never blank");
    }
  }

  @Override
  public String toString() {
    return "PasswordHash[hidden]";
  }
}
