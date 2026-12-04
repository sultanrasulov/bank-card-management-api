package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R16")
class PasswordTest {

  private static final String LATIN = "a";
  private static final String CYRILLIC = "\u0436";
  // An emoji outside the Basic Multilingual Plane: one code point, two chars, four bytes.
  private static final String EMOJI = "\uD83D\uDE00";

  @ParameterizedTest
  @ValueSource(strings = {LATIN, CYRILLIC, EMOJI})
  void fifteenCharactersPassAndFourteenAreRefused(String character) {
    assertThat(new Password(character.repeat(15)).value()).isEqualTo(character.repeat(15));
    assertInvalid(character.repeat(14));
  }

  @Test
  void seventyTwoBytesPassAndSeventyThreeAreRefused() {
    assertThat(new Password(LATIN.repeat(72)).value()).hasSize(72);
    assertThat(new Password(CYRILLIC.repeat(36)).value().getBytes(StandardCharsets.UTF_8))
        .hasSize(72);
    assertInvalid(LATIN.repeat(73));
    assertInvalid(CYRILLIC.repeat(36) + LATIN);
    assertInvalid(CYRILLIC.repeat(37));
  }

  @ParameterizedTest
  @ValueSource(strings = {"\uD800", "\uDC00", "\uDC00\uD800"})
  void aStringThatIsNotWellFormedIsRefused(String broken) {
    assertInvalid(LATIN.repeat(15) + broken);
    assertInvalid(broken + LATIN.repeat(15));
  }

  @Test
  void aComposedAndADecomposedLetterAreOnePassword() {
    String composed = "\u00e9".repeat(15);
    String decomposed = "e\u0301".repeat(15);

    assertThat(new Password(decomposed)).isEqualTo(new Password(composed));
    assertThat(new Password(decomposed).value()).isEqualTo(composed);
  }

  // Fourteen decomposed letters are 28 chars, but 14 characters once composed.
  @Test
  void theLengthIsCountedAfterNormalization() {
    assertInvalid("e\u0301".repeat(14));
  }

  @Test
  void theTextFormShowsNoPartOfThePassword() {
    Password password = new Password("correct-horse-battery");

    assertThat(password).hasToString("Password[hidden]");
  }

  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> new Password(null));
  }

  private static void assertInvalid(String text) {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> new Password(text))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.PASSWORD_INVALID);
  }
}
