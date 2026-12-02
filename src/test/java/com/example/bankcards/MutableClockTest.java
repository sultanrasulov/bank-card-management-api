package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class MutableClockTest {

  private final MutableClock clock = new MutableClock();

  @Test
  void startsAtAFixedInstantInUtc() {
    assertThat(clock.instant()).isEqualTo(MutableClock.START);
    assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
  }

  @Test
  void advancesAndKeepsMicroseconds() {
    clock.advance(Duration.ofNanos(1_500));

    assertThat(clock.instant()).isEqualTo(MutableClock.START.plusNanos(1_000));
  }

  @Test
  void isSetAndResetToTheStart() {
    clock.set(Instant.parse("2030-01-01T00:00:00.123456789Z"));
    assertThat(clock.instant()).isEqualTo(Instant.parse("2030-01-01T00:00:00.123456Z"));

    clock.reset();

    assertThat(clock.instant()).isEqualTo(MutableClock.START);
  }
}
