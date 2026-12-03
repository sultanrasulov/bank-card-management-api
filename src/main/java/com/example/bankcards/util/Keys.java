package com.example.bankcards.util;

import java.util.Objects;

/** The rule every key of this package shares. */
final class Keys {

  static final int LENGTH = 32;

  private Keys() {}

  /** A copy of the key, so a later change to the caller's array changes nothing here. */
  static byte[] copyOf(byte[] key) {
    Objects.requireNonNull(key, "key");
    if (key.length != LENGTH) {
      throw new IllegalArgumentException("A key is 32 bytes");
    }
    return key.clone();
  }
}
