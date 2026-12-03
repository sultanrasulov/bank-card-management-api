package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R22")
class EventTimeTest {

  private static final Instant EARLIER = Instant.parse("2026-12-03T10:15:30.123456Z");
  private static final Instant LATER = EARLIER.plusNanos(1_000);

  @Test
  void momentsOfDifferentEventsCompare() {
    assertThat(new IssuedAt(EARLIER).isBefore(new ClosedAt(LATER))).isTrue();
    assertThat(new ClosedAt(LATER).isBefore(new IssuedAt(EARLIER))).isFalse();
    assertThat(new RegisteredAt(EARLIER).isBefore(new PasswordChangedAt(EARLIER))).isFalse();
  }

  @Test
  void anEventTimeKeepsItsInstant() {
    assertThat(new RegisteredAt(EARLIER).value()).isEqualTo(EARLIER);
  }

  @Test
  void eventsOfDifferentKindsAreNeverEqual() {
    assertThat(new IssuedAt(EARLIER)).isNotEqualTo(new ClosedAt(EARLIER));
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> new RegisteredAt(null));
    assertThatNullPointerException().isThrownBy(() -> new PasswordChangedAt(null));
    assertThatNullPointerException().isThrownBy(() -> new IssuedAt(null));
    assertThatNullPointerException().isThrownBy(() -> new ClosedAt(null));
  }
}
