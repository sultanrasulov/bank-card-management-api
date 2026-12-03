package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R22")
class DomainExceptionTest {

  @Test
  void theMessageIsTheCodeAlone() {
    DomainException error = new DomainException(DomainCode.MONEY_INVALID);

    assertThat(error.code()).isEqualTo(DomainCode.MONEY_INVALID);
    assertThat(error).hasMessage("money.invalid").hasNoCause();
  }

  @Test
  void everyCodeIsWrittenAsItsAreaAndItsCase() {
    assertThat(Arrays.stream(DomainCode.values()).map(DomainCode::code))
        .allMatch(code -> code.matches("[a-z_]+\\.[a-z_]+"));
  }
}
