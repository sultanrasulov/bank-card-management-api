package com.example.bankcards;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The integration tests' clock: a test moves time to expire a card, a token or a window instead of
 * waiting. It keeps the production clock's microsecond precision.
 */
public final class MutableClock extends Clock {

  public static final Instant START = Instant.parse("2026-06-15T09:00:00Z");

  private final AtomicReference<Instant> now = new AtomicReference<>(START);

  @Override
  public ZoneId getZone() {
    return ZoneOffset.UTC;
  }

  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("The test clock is UTC, as the production clock is");
  }

  @Override
  public Instant instant() {
    return now.get();
  }

  public void set(Instant instant) {
    now.set(instant.truncatedTo(ChronoUnit.MICROS));
  }

  public void advance(Duration duration) {
    now.updateAndGet(instant -> instant.plus(duration).truncatedTo(ChronoUnit.MICROS));
  }

  void reset() {
    now.set(START);
  }
}
