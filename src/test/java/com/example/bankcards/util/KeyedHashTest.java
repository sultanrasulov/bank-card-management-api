package com.example.bankcards.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Arrays;
import java.util.HexFormat;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R16")
class KeyedHashTest {

  private static final String NUMBER = "4000001234567899";

  private final KeyedHash hash = new KeyedHash(AesGcmCipherTest.key(1));

  @Test
  void theHashIsHmacSha256OfTheDigits() {
    // Computed apart from the JDK: printf %s 4000001234567899 | openssl dgst -sha256 -mac HMAC
    // -macopt hexkey: followed by 07 written 32 times.
    assertThat(HexFormat.of().formatHex(new KeyedHash(AesGcmCipherTest.key(7)).hash(NUMBER)))
        .isEqualTo("27b2d70230682866d99177fdff692b25465d1e7d3bd37cda544b58909f6449e5");
  }

  @Test
  void theHashIsThirtyTwoBytesAndTheSameForOneNumber() {
    assertThat(hash.hash(NUMBER)).hasSize(32).isEqualTo(hash.hash(NUMBER));
  }

  @Test
  void anotherNumberGivesAnotherHash() {
    assertThat(hash.hash(NUMBER)).isNotEqualTo(hash.hash("4111111111111111"));
  }

  @Test
  void anotherKeyGivesAnotherHash() {
    assertThat(new KeyedHash(AesGcmCipherTest.key(2)).hash(NUMBER)).isNotEqualTo(hash.hash(NUMBER));
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 16, 31, 33})
  void aKeyOfOtherThanThirtyTwoBytesIsRefused(int length) {
    byte[] key = new byte[length];

    assertThatIllegalArgumentException().isThrownBy(() -> new KeyedHash(key));
  }

  @Test
  void aChangeToTheKeyArrayAfterwardsChangesNothing() {
    byte[] key = AesGcmCipherTest.key(1);
    KeyedHash own = new KeyedHash(key);
    byte[] before = own.hash(NUMBER);
    Arrays.fill(key, (byte) 0);

    assertThat(HexFormat.of().formatHex(own.hash(NUMBER)))
        .isEqualTo(HexFormat.of().formatHex(before));
  }
}
