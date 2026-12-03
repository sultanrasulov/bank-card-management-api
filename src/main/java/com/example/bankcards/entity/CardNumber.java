package com.example.bankcards.entity;

import java.util.Objects;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;

/**
 * A card number: 16 digits whose last is the Luhn check digit. It shows only its mask, so it cannot
 * reach a log by accident. No client sends one; a number out of rule is a defect.
 */
public record CardNumber(String digits) {

  private static final int LENGTH = 16;
  private static final Pattern NUMBER = Pattern.compile("[0-9]{16}");
  private static final Pattern BIN = Pattern.compile("[0-9]{6}");

  public CardNumber {
    Objects.requireNonNull(digits, "digits");
    // The message names no digit of the number it refuses.
    if (!NUMBER.matcher(digits).matches()
        || checkDigit(digits.substring(0, LENGTH - 1)) != digits.charAt(LENGTH - 1)) {
      throw new IllegalArgumentException(
          "A card number is sixteen digits with a valid check digit");
    }
  }

  /**
   * A number of the bank's prefix: the digits after it drawn from the source, then its check digit.
   */
  public static CardNumber generate(String bin, RandomGenerator random) {
    Objects.requireNonNull(bin, "bin");
    Objects.requireNonNull(random, "random");
    if (!BIN.matcher(bin).matches()) {
      throw new IllegalArgumentException("A bank's prefix is six digits");
    }
    StringBuilder payload = new StringBuilder(bin);
    while (payload.length() < LENGTH - 1) {
      payload.append((char) ('0' + random.nextInt(10)));
    }
    return new CardNumber(payload.toString() + checkDigit(payload));
  }

  public String lastFour() {
    return digits.substring(LENGTH - 4);
  }

  public String masked() {
    return "**** **** **** " + lastFour();
  }

  @Override
  public String toString() {
    return masked();
  }

  // Luhn: from the rightmost digit of the payload, every other digit is doubled, starting with it.
  private static char checkDigit(CharSequence payload) {
    int sum = 0;
    for (int i = 0; i < payload.length(); i++) {
      int digit = payload.charAt(payload.length() - 1 - i) - '0';
      if (i % 2 == 0) {
        digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
      }
      sum += digit;
    }
    return (char) ('0' + (10 - sum % 10) % 10);
  }
}
