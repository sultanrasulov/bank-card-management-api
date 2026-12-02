package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;

class ComposeFileTest {

  @Test
  void theDatabaseImageIsPinnedByItsTagAndDigest() {
    assertThat(ComposeFile.image("postgres")).matches("postgres:[^@]+@sha256:[0-9a-f]{64}");
  }

  @Test
  void aServiceWithoutAnImageFails() {
    assertThatIllegalStateException()
        .isThrownBy(() -> ComposeFile.image("nothing"))
        .withMessageContaining("nothing");
  }
}
