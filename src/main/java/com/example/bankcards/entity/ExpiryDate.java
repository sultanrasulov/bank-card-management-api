package com.example.bankcards.entity;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;

/** The month and year through whose last day a card is valid. */
public record ExpiryDate(YearMonth value) {

  private static final int DEFAULT_YEARS = 4;

  public ExpiryDate {
    Objects.requireNonNull(value, "value");
  }

  /** The expiry date of a card issued on the given day when none is chosen. */
  public static ExpiryDate defaultFor(LocalDate issueDate) {
    return new ExpiryDate(YearMonth.from(issueDate).plusYears(DEFAULT_YEARS));
  }

  public boolean isExpiredOn(LocalDate date) {
    return YearMonth.from(date).isAfter(value);
  }
}
