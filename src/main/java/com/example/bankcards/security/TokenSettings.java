package com.example.bankcards.security;

import java.time.Duration;
import java.util.Objects;

/**
 * How the service issues its tokens.
 *
 * @param ttl how long a token stays valid after it is issued
 */
public record TokenSettings(Duration ttl) {

  public TokenSettings {
    Objects.requireNonNull(ttl, "ttl");
    if (ttl.compareTo(Duration.ofSeconds(1)) < 0 || ttl.compareTo(Duration.ofMinutes(30)) > 0) {
      throw new IllegalArgumentException("A token lives from one second to thirty minutes");
    }
  }
}
