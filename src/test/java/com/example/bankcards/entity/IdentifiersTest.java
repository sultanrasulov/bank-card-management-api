package com.example.bankcards.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

@Tag("R22")
class IdentifiersTest {

  private static final UUID NIL = new UUID(0, 0);
  private static final UUID SOME = UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2e");

  static Stream<Function<UUID, Object>> identifiers() {
    return Stream.of(UserId::new, CardId::new, IdempotencyKey::new);
  }

  @ParameterizedTest
  @MethodSource("identifiers")
  void theNilUuidIsInvalid(Function<UUID, Object> identifier) {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> identifier.apply(NIL))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.IDENTIFIER_INVALID);
  }

  // On purpose: a framework outside null-marked code, such as Hibernate, can still pass null.
  @SuppressWarnings("NullAway")
  @ParameterizedTest
  @MethodSource("identifiers")
  void nullIsRefused(Function<UUID, Object> identifier) {
    assertThatNullPointerException().isThrownBy(() -> identifier.apply(null));
  }

  @ParameterizedTest
  @MethodSource("identifiers")
  void oneUuidIsOneValue(Function<UUID, Object> identifier) {
    assertThat(identifier.apply(SOME)).isEqualTo(identifier.apply(SOME));
  }

  @Test
  void anIdentifierKeepsItsUuid() {
    assertThat(new UserId(SOME).value()).isEqualTo(SOME);
    assertThat(new CardId(SOME).value()).isEqualTo(SOME);
    assertThat(new IdempotencyKey(SOME).value()).isEqualTo(SOME);
  }
}
