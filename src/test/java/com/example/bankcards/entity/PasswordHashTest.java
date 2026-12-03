package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R22")
class PasswordHashTest {

  private static final String HASH = "{bcrypt}$2a$12$abcdefghijklmnopqrstuv";

  @Test
  void aHashKeepsItsValue() {
    assertThat(new PasswordHash(HASH).value()).isEqualTo(HASH);
  }

  @Test
  void theTextFormShowsNoPartOfTheHash() {
    assertThat(new PasswordHash(HASH).toString()).doesNotContain("bcrypt", "$2a", "abc");
    assertThat(new PasswordHash(HASH)).hasToString("PasswordHash[hidden]");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " ", "\t"})
  void aBlankHashIsADefect(String text) {
    assertThatIllegalArgumentException().isThrownBy(() -> new PasswordHash(text));
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @Test
  void nullIsRefused() {
    assertThatNullPointerException().isThrownBy(() -> new PasswordHash(null));
  }
}
