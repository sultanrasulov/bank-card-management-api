package com.example.bankcards.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Identifiers of RFC 9562 §5.7: the time in their first 48 bits, random bits after it. */
class UuidV7GeneratorTest {

  private static final Instant NOW = Instant.parse("2026-12-05T10:15:30.123456Z");

  private final UuidV7Generator generator = new UuidV7Generator(new SecureRandom());

  @Test
  void anIdentifierHasVersionSevenAndTheVariantOfTheRfc() {
    UUID id = generator.next(NOW);

    assertThat(id.version()).isEqualTo(7);
    assertThat(id.variant()).isEqualTo(2);
  }

  @Test
  void itsFirst48BitsAreTheMillisecondsOfNow() {
    UUID id = generator.next(NOW);

    assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(NOW.toEpochMilli());
  }

  @Test
  void twoIdentifiersOfOneMillisecondDiffer() {
    assertThat(generator.next(NOW)).isNotEqualTo(generator.next(NOW));
  }

  // UUID.compareTo compares the most significant bits first, as signed longs; the time in the
  // top 48 bits keeps the sign bit clear until the year 6429.
  @Test
  void oneFromALaterMillisecondSortsLater() {
    for (int i = 0; i < 1000; i++) {
      UUID earlier = generator.next(NOW);
      UUID later = generator.next(NOW.plusMillis(1));

      assertThat(later).isGreaterThan(earlier);
    }
  }

  @Test
  void aTimeBeforeTheEpochIsADefect() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> generator.next(Instant.EPOCH.minusMillis(1)));
  }

  @Test
  void aTimeBeyond48BitsIsADefect() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> generator.next(Instant.ofEpochMilli(1L << 48)));
  }
}
