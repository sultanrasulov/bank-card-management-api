package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R22")
class MoneyTest {

  private static final String LARGEST = "99999999999999999.99";

  @Test
  void amountsThatDifferOnlyInScaleAreOneValueWithScaleTwo() {
    Money money = Money.parse("10");

    assertThat(money).isEqualTo(Money.parse("10.0")).isEqualTo(Money.parse("10.00"));
    assertThat(new Money(new BigDecimal("10.000"))).isEqualTo(money);
    assertThat(money.amount().scale()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "10.005",
        "-1",
        "+1",
        "1e3",
        "1E3",
        "1,00",
        " 1",
        "1 ",
        "",
        ".5",
        "1.",
        "0x10",
        "\u0661\u0660",
        "10\n"
      })
  void textOutsideThePatternIsInvalid(String text) {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> Money.parse(text))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.MONEY_INVALID);
  }

  @Test
  void thePatternIsTheOneTheParserApplies() {
    assertThat("12345678901234567.89").matches(Money.PATTERN);
    assertThat("123456789012345678").doesNotMatch(Money.PATTERN);
  }

  @Test
  void theLargestAmountIsAccepted() {
    assertThat(Money.parse(LARGEST).amount()).isEqualByComparingTo(LARGEST);
  }

  @Test
  void anAmountAboveTheLargestIsInvalid() {
    BigDecimal aboveTheLargest = new BigDecimal(LARGEST).add(new BigDecimal("0.01"));

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> new Money(aboveTheLargest))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.MONEY_INVALID);
  }

  @Test
  void aNegativeAmountIsInvalid() {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> new Money(new BigDecimal("-0.01")))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.MONEY_INVALID);
  }

  @Test
  void aThirdFractionDigitIsInvalidAndNeverRounded() {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> new Money(new BigDecimal("10.005")))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.MONEY_INVALID);
  }

  @Test
  void plusAndMinusKeepTheScale() {
    assertThat(Money.parse("10.50").plus(Money.parse("0.5"))).isEqualTo(Money.parse("11"));
    assertThat(Money.parse("10").minus(Money.parse("0.01"))).isEqualTo(Money.parse("9.99"));
    assertThat(Money.parse("10").minus(Money.parse("10"))).isEqualTo(Money.ZERO);
  }

  @Test
  void plusUpToTheLargestIsAccepted() {
    Money almostLargest = Money.parse("99999999999999999.98");

    assertThat(almostLargest.plus(Money.parse("0.01"))).isEqualTo(Money.parse(LARGEST));
  }

  @Test
  void whetherASumFitsIsAnsweredWithoutAnError() {
    Money largest = Money.parse(LARGEST);

    assertThat(Money.parse("99999999999999999.98").canAdd(Money.parse("0.01"))).isTrue();
    assertThat(largest.canAdd(Money.ZERO)).isTrue();
    assertThat(largest.canAdd(Money.parse("0.01"))).isFalse();
    assertThat(largest.canAdd(largest)).isFalse();
  }

  @Test
  void plusAboveTheLargestIsADefect() {
    Money largest = Money.parse(LARGEST);

    assertThatIllegalArgumentException().isThrownBy(() -> largest.plus(Money.parse("0.01")));
  }

  @Test
  void minusBelowZeroIsADefect() {
    Money cent = Money.parse("0.01");

    assertThatIllegalArgumentException().isThrownBy(() -> Money.ZERO.minus(cent));
  }

  @Test
  void zeroIsNeitherPositiveNorAnythingButZero() {
    assertThat(Money.ZERO.isZero()).isTrue();
    assertThat(Money.ZERO.isPositive()).isFalse();
    assertThat(Money.parse("0.01").isZero()).isFalse();
    assertThat(Money.parse("0.01").isPositive()).isTrue();
  }

  @Test
  void amountsCompareByValue() {
    assertThat(Money.parse("1")).isLessThan(Money.parse("1.01"));
    assertThat(Money.parse("2")).isGreaterThan(Money.parse("1.99"));
    assertThat(Money.parse("1")).isEqualByComparingTo(Money.parse("1.00"));
  }

  @Test
  void theTextFormHasTwoFractionDigitsAndNoExponent() {
    assertThat(Money.parse("10")).hasToString("10.00");
    assertThat(Money.parse(LARGEST)).hasToString(LARGEST);
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> Money.parse(null));
    assertThatNullPointerException().isThrownBy(() -> new Money(null));
  }
}
