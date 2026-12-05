package com.example.bankcards.util;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * Identifiers of version 7 (RFC 9562 §5.7): the milliseconds of the use case's time in the first 48
 * bits, so identifiers made later sort later and an index stays compact, and 74 random bits after
 * them, drawn from a {@link SecureRandom}, so an identifier in a URL cannot be guessed.
 */
public final class UuidV7Generator {

  private static final long MAX_MILLIS = (1L << 48) - 1;
  private static final long VERSION = 0x7000L;
  private static final long VARIANT = 0x8000_0000_0000_0000L;

  private final SecureRandom random;

  public UuidV7Generator(SecureRandom random) {
    this.random = random;
  }

  /** A new identifier whose time is {@code now}. */
  public UUID next(Instant now) {
    long millis = now.toEpochMilli();
    if (millis < 0 || millis > MAX_MILLIS) {
      throw new IllegalArgumentException("A version 7 identifier holds a time from 1970 to 10889");
    }
    long mostSignificant = millis << 16 | VERSION | (random.nextLong() & 0x0FFFL);
    long leastSignificant = VARIANT | (random.nextLong() >>> 2);
    return new UUID(mostSignificant, leastSignificant);
  }
}
