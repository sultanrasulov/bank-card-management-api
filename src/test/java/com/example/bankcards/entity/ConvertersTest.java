package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.AttributeConverter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("R22")
class ConvertersTest {

  private static final Instant NOW = Instant.parse("2026-12-03T10:15:30.123456Z");

  static Stream<Arguments> converters() {
    return Stream.of(
        Arguments.of(new RegisteredAtConverter(), new RegisteredAt(NOW), NOW),
        Arguments.of(new PasswordChangedAtConverter(), new PasswordChangedAt(NOW), NOW),
        Arguments.of(new IssuedAtConverter(), new IssuedAt(NOW), NOW),
        Arguments.of(new ClosedAtConverter(), new ClosedAt(NOW), NOW),
        Arguments.of(new MoneyConverter(), Money.parse("10.5"), new BigDecimal("10.50")),
        Arguments.of(
            new ExpiryDateConverter(),
            new ExpiryDate(YearMonth.of(2030, 2)),
            LocalDate.of(2030, 2, 1)),
        Arguments.of(new UsernameConverter(), new Username("alice"), "alice"),
        Arguments.of(new PasswordHashConverter(), new PasswordHash("{bcrypt}x"), "{bcrypt}x"));
  }

  @ParameterizedTest
  @MethodSource("converters")
  <X, Y> void aValueRoundTripsThroughItsColumn(
      AttributeConverter<X, Y> converter, X value, Y column) {
    assertThat(converter.convertToDatabaseColumn(value)).isEqualTo(column);
    assertThat(converter.convertToEntityAttribute(column)).isEqualTo(value);
  }

  // On purpose: a nullable column, such as closed_at, arrives as null and must stay null.
  @ParameterizedTest
  @MethodSource("converters")
  @SuppressWarnings("NullAway")
  <X, Y> void nullStaysNull(AttributeConverter<X, Y> converter, X value, Y column) {
    assertThat(converter.convertToDatabaseColumn(null)).isNull();
    assertThat(converter.convertToEntityAttribute(null)).isNull();
  }
}
