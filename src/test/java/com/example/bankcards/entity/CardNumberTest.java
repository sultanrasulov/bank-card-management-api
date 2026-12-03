package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.SplittableRandom;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R22")
class CardNumberTest {

  private static final String BIN = "400000";
  private static final String VALID = "4000001234567899";

  @Test
  void everyGeneratedNumberHasSixteenDigitsTheBinAndAValidCheckDigit() {
    IntStream.range(0, 1000)
        .mapToObj(seed -> CardNumber.generate(BIN, new SplittableRandom(seed)).digits())
        .forEach(digits ->
            assertThat(digits)
                .hasSize(16)
                .startsWith(BIN)
                .containsOnlyDigits()
                .satisfies(number -> assertThat(passesLuhn(number)).isTrue()));
  }

  @Test
  void oneSeedGivesOneNumber() {
    assertThat(CardNumber.generate(BIN, new SplittableRandom(42)))
        .isEqualTo(CardNumber.generate(BIN, new SplittableRandom(42)));
  }

  @Test
  void aNumberWithAValidCheckDigitIsAccepted() {
    assertThat(new CardNumber(VALID).digits()).isEqualTo(VALID);
  }

  @Test
  void aWrongCheckDigitIsADefectWhoseMessageHoldsNoDigit() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new CardNumber("4000001234567898"))
        .withMessageNotContainingAny("0", "1", "2", "3", "4", "5", "6", "7", "8", "9");
  }

  @ParameterizedTest
  @ValueSource(strings = {"400000123456789", "40000012345678999", "4000 0012 3456 7899", "", "x"})
  void anythingButSixteenDigitsIsADefect(String text) {
    assertThatIllegalArgumentException().isThrownBy(() -> new CardNumber(text));
  }

  @Test
  void nonAsciiDigitsAreADefect() {
    // Arabic-Indic digits are digits to Character.isDigit, never to a card number.
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new CardNumber(
                "\u0664\u0660\u0660\u0660\u0660\u0660\u0661\u0662\u0663\u0664\u0665\u0666\u0667\u0668\u0669\u0669"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"40000", "4000000", "40000a"})
  void aBinOfOtherThanSixDigitsIsADefect(String bin) {
    SplittableRandom random = new SplittableRandom(1);

    assertThatIllegalArgumentException().isThrownBy(() -> CardNumber.generate(bin, random));
  }

  @Test
  @Tag("R3")
  void theNumberShowsOnlyItsMask() {
    CardNumber number = new CardNumber(VALID);

    assertThat(number.lastFour()).isEqualTo("7899");
    assertThat(number.masked()).isEqualTo("**** **** **** 7899");
    assertThat(number).hasToString("**** **** **** 7899");
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    SplittableRandom random = new SplittableRandom(1);

    assertThatNullPointerException().isThrownBy(() -> new CardNumber(null));
    assertThatNullPointerException().isThrownBy(() -> CardNumber.generate(null, random));
    assertThatNullPointerException().isThrownBy(() -> CardNumber.generate(BIN, null));
  }

  // Written apart from the production code, so a shared mistake cannot pass.
  private static boolean passesLuhn(String number) {
    int sum = 0;
    for (int i = 0; i < number.length(); i++) {
      int digit = number.charAt(number.length() - 1 - i) - '0';
      if (i % 2 == 1) {
        digit = digit * 2 > 9 ? digit * 2 - 9 : digit * 2;
      }
      sum += digit;
    }
    return sum % 10 == 0;
  }
}
