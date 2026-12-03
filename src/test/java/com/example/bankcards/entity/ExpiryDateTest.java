package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R22")
class ExpiryDateTest {

  private final ExpiryDate february2030 = new ExpiryDate(YearMonth.of(2030, 2));

  @Test
  void aCardIsValidThroughTheLastDayOfItsExpiryMonth() {
    assertThat(february2030.isExpiredOn(LocalDate.of(2030, 1, 31))).isFalse();
    assertThat(february2030.isExpiredOn(LocalDate.of(2030, 2, 1))).isFalse();
    assertThat(february2030.isExpiredOn(LocalDate.of(2030, 2, 28))).isFalse();
  }

  @Test
  void aCardExpiresOnTheFirstDayAfterItsExpiryMonth() {
    assertThat(february2030.isExpiredOn(LocalDate.of(2030, 3, 1))).isTrue();
    assertThat(february2030.isExpiredOn(LocalDate.of(2031, 1, 1))).isTrue();
  }

  @Test
  void theDefaultIsTheIssueMonthFourYearsLater() {
    assertThat(ExpiryDate.defaultFor(LocalDate.of(2026, 1, 31)))
        .isEqualTo(new ExpiryDate(YearMonth.of(2030, 1)));
    assertThat(ExpiryDate.defaultFor(LocalDate.of(2028, 2, 29)))
        .isEqualTo(new ExpiryDate(YearMonth.of(2032, 2)));
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> new ExpiryDate(null));
    assertThatNullPointerException().isThrownBy(() -> february2030.isExpiredOn(null));
    assertThatNullPointerException().isThrownBy(() -> ExpiryDate.defaultFor(null));
  }
}
