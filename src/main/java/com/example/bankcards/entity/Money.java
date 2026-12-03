package com.example.bankcards.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * An amount of money in the bank's one currency: not negative, at most two fraction digits, never
 * rounded, and no larger than a {@code numeric(19,2)} column holds.
 */
public record Money(BigDecimal amount) implements Comparable<Money> {

  /** The only text form of an amount the API accepts. */
  public static final String PATTERN = "^\\d{1,17}(\\.\\d{1,2})?$";

  private static final int SCALE = 2;
  private static final BigDecimal LARGEST = new BigDecimal("99999999999999999.99");
  private static final Pattern TEXT = Pattern.compile(PATTERN);

  // After the constants above: its constructor reads them.
  public static final Money ZERO = new Money(BigDecimal.ZERO);

  public Money {
    Objects.requireNonNull(amount, "amount");
    if (!isWithinRange(amount)) {
      throw new DomainException(DomainCode.MONEY_INVALID);
    }
    amount = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
  }

  public static Money parse(String text) {
    Objects.requireNonNull(text, "text");
    if (!TEXT.matcher(text).matches()) {
      throw new DomainException(DomainCode.MONEY_INVALID);
    }
    return new Money(new BigDecimal(text));
  }

  /** The sum; a sum above the largest amount is a defect, since the card checks its limit first. */
  public Money plus(Money other) {
    BigDecimal sum = amount.add(other.amount);
    if (sum.compareTo(LARGEST) > 0) {
      throw new IllegalArgumentException("The sum exceeds the largest amount");
    }
    return new Money(sum);
  }

  /** The difference; a negative one is a defect, since the card checks its funds first. */
  public Money minus(Money other) {
    BigDecimal difference = amount.subtract(other.amount);
    if (difference.signum() < 0) {
      throw new IllegalArgumentException("The difference is negative");
    }
    return new Money(difference);
  }

  public boolean isZero() {
    return amount.signum() == 0;
  }

  public boolean isPositive() {
    return amount.signum() > 0;
  }

  @Override
  public int compareTo(Money other) {
    return amount.compareTo(other.amount);
  }

  @Override
  public String toString() {
    return amount.toPlainString();
  }

  private static boolean isWithinRange(BigDecimal amount) {
    return amount.signum() >= 0
        && amount.compareTo(LARGEST) <= 0
        && amount.stripTrailingZeros().scale() <= SCALE;
  }
}
