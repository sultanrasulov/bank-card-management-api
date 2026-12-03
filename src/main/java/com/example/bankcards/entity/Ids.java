package com.example.bankcards.entity;

import java.util.Objects;
import java.util.UUID;

/** The rule every identifier shares. */
final class Ids {

  private static final UUID NIL = new UUID(0, 0);

  private Ids() {}

  /** The value itself, when it is a UUID other than the nil one. */
  static UUID require(UUID value) {
    Objects.requireNonNull(value, "value");
    if (value.equals(NIL)) {
      throw new DomainException(DomainCode.IDENTIFIER_INVALID);
    }
    return value;
  }
}
