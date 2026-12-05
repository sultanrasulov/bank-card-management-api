package com.example.bankcards.security;

import java.time.Duration;
import java.util.Objects;

/**
 * How many attempts the throttle allows, and how much it remembers.
 *
 * @param pairLimit the attempts of one username at login, or of one user changing their own
 *     password, from one address within the window
 * @param addressLimit the attempts of one address, across usernames, within the window
 * @param window how long an attempt counts
 * @param maxEntries the keys the throttle remembers at most
 */
public record ThrottleSettings(int pairLimit, int addressLimit, Duration window, int maxEntries) {

  public ThrottleSettings {
    Objects.requireNonNull(window, "window");
    if (pairLimit < 1 || addressLimit < 1) {
      throw new IllegalArgumentException("A limit allows at least one attempt");
    }
    if (window.compareTo(Duration.ofSeconds(1)) < 0) {
      throw new IllegalArgumentException("An attempt counts for at least one second");
    }
    // One login reserves two keys, so a smaller store would forget a key of the same attempt.
    if (maxEntries < 2) {
      throw new IllegalArgumentException("The throttle remembers at least two keys");
    }
  }
}
