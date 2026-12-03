package com.example.bankcards.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.IdempotencyKey;
import com.example.bankcards.entity.UserId;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.type.format.FormatMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class IdentifierJavaTypeTest {

  private static final UUID SOME = UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2e");

  // The type converts without a session or a format mapper; any use of them fails the test.
  private static final WrapperOptions NO_OPTIONS =
      new WrapperOptions() {
        @Override
        public SharedSessionContractImplementor getSession() {
          throw new UnsupportedOperationException();
        }

        @Override
        public FormatMapper getXmlFormatMapper() {
          throw new UnsupportedOperationException();
        }

        @Override
        public FormatMapper getJsonFormatMapper() {
          throw new UnsupportedOperationException();
        }
      };

  static Stream<Arguments> types() {
    return Stream.of(
        Arguments.of(IdentifierJavaType.USER_ID, (Function<UUID, Object>) UserId::new),
        Arguments.of(IdentifierJavaType.CARD_ID, (Function<UUID, Object>) CardId::new),
        Arguments.of(
            IdentifierJavaType.IDEMPOTENCY_KEY, (Function<UUID, Object>) IdempotencyKey::new));
  }

  @ParameterizedTest
  @MethodSource("types")
  <T> void theTextFormIsTheBareUuidAndParsesBack(
      IdentifierJavaType<T> type, Function<UUID, T> identifier) {
    T value = identifier.apply(SOME);

    assertThat(type.toString(value)).isEqualTo(SOME.toString());
    assertThat(type.fromString(type.toString(value))).isEqualTo(value);
  }

  @ParameterizedTest
  @MethodSource("types")
  <T> void wrapTakesAUuidOrTheIdentifierItself(
      IdentifierJavaType<T> type, Function<UUID, T> identifier) {
    T value = identifier.apply(SOME);

    assertThat(type.wrap(SOME, NO_OPTIONS)).isEqualTo(value);
    assertThat(type.wrap(value, NO_OPTIONS)).isSameAs(value);
    assertThat(type.wrap(null, NO_OPTIONS)).isNull();
  }

  @ParameterizedTest
  @MethodSource("types")
  <T> void unwrapGivesTheUuidOrTheIdentifierItself(
      IdentifierJavaType<T> type, Function<UUID, T> identifier) {
    T value = identifier.apply(SOME);

    assertThat(type.unwrap(value, UUID.class, NO_OPTIONS)).isEqualTo(SOME);
    assertThat(type.unwrap(value, type.getJavaTypeClass(), NO_OPTIONS)).isSameAs(value);
    assertThat(type.unwrap(null, UUID.class, NO_OPTIONS)).isNull();
  }
}
