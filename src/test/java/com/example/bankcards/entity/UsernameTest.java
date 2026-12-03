package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.Locale;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R22")
class UsernameTest {

  @Test
  void aUsernameIsOneValueWhateverItsCase() {
    assertThat(new Username("Admin")).isEqualTo(new Username("admin"));
    assertThat(new Username("Admin").value()).isEqualTo("admin");
  }

  @Test
  void theCaseIsLoweredTheSameUnderATurkishDefaultLocale() {
    Locale before = Locale.getDefault();
    try {
      Locale.setDefault(Locale.forLanguageTag("tr-TR"));

      assertThat(new Username("TITLE").value()).isEqualTo("title");
    } finally {
      Locale.setDefault(before);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"abc", "a.b_c-d", "user42"})
  void lettersDigitsDotsUnderscoresAndHyphensAreAccepted(String text) {
    assertThat(new Username(text).value()).isEqualTo(text);
  }

  @Test
  void threeToFiftyCharactersAreAccepted() {
    assertThat(new Username("a".repeat(3)).value()).hasSize(3);
    assertThat(new Username("a".repeat(50)).value()).hasSize(50);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "ab",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
        "a b",
        "a@b",
        "\u0430\u0431\u0432",
        // A dotted capital I lowers to i and a combining dot, which the rule refuses.
        "\u0130van",
        ""
      })
  void anythingElseIsInvalid(String text) {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> new Username(text))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.USERNAME_INVALID);
  }

  @Test
  void aKelvinSignLowersToTheLetterK() {
    assertThat(new Username("\u212Aate")).isEqualTo(new Username("kate"));
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> new Username(null));
  }
}
