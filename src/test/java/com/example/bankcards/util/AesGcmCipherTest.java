package com.example.bankcards.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("R3")
@Tag("R16")
class AesGcmCipherTest {

  private static final String NUMBER = "4000001234567899";
  private static final String[] DIGITS = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};

  private final AesGcmCipher cipher = new AesGcmCipher(key(1));

  @Test
  void aNumberEncryptsToFortyFiveBytesAndDecryptsBack() {
    byte[] stored = cipher.encrypt(NUMBER);

    assertThat(stored).hasSize(45);
    assertThat(cipher.decrypt(stored)).isEqualTo(NUMBER);
  }

  @Test
  void aValueSealedOutsideTheJdkDecrypts() {
    // Sealed apart from the JDK, by OpenSSL through Python's cryptography:
    // AESGCM(bytes([7]) * 32).encrypt(bytes(range(12)), b"4000001234567899", b"\x01").
    // It pins the stored format, which a round trip cannot: a change made on both sides would
    // still round-trip, and the rows already written would no longer decrypt.
    String version = "01";
    String nonce = "000102030405060708090a0b";
    String ciphertext = "2cb1d9402d39e87b4486d0aad56055c3";
    String tag = "f3e1f4276aa44cf44cb9b3386d0238b0";

    byte[] stored = HexFormat.of().parseHex(version + nonce + ciphertext + tag);

    assertThat(new AesGcmCipher(key(7)).decrypt(stored)).isEqualTo(NUMBER);
  }

  @Test
  void twoEncryptionsOfOneNumberDiffer() {
    assertThat(cipher.encrypt(NUMBER)).isNotEqualTo(cipher.encrypt(NUMBER));
  }

  @Test
  void theStoredValueHoldsNoDigitOfTheNumberInClear() {
    assertThat(new String(cipher.encrypt(NUMBER), StandardCharsets.ISO_8859_1))
        .doesNotContain(NUMBER)
        .doesNotContain(NUMBER.substring(0, 8))
        .doesNotContain(NUMBER.substring(8));
  }

  @Test
  void everyChangedByteFailsDecryption() {
    byte[] stored = cipher.encrypt(NUMBER);

    IntStream.range(0, stored.length)
        .forEach(index -> {
          byte[] changed = stored.clone();
          changed[index] ^= 1;

          assertFailsDecryption(changed);
        });
  }

  @Test
  void anUnknownVersionByteFailsDecryption() {
    byte[] stored = cipher.encrypt(NUMBER);
    stored[0] = 2;

    assertFailsDecryption(stored);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 1, 13, 28, 44})
  void aTruncatedOrEmptyValueFailsDecryption(int length) {
    assertFailsDecryption(Arrays.copyOf(cipher.encrypt(NUMBER), length));
  }

  @Test
  void anotherKeyFailsDecryption() {
    byte[] stored = cipher.encrypt(NUMBER);

    assertThatExceptionOfType(DecryptionException.class)
        .isThrownBy(() -> new AesGcmCipher(key(2)).decrypt(stored));
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 16, 31, 33})
  void aKeyOfOtherThanThirtyTwoBytesIsRefused(int length) {
    byte[] key = new byte[length];

    assertThatIllegalArgumentException().isThrownBy(() -> new AesGcmCipher(key));
  }

  @Test
  void aChangeToTheKeyArrayAfterwardsChangesNothing() {
    byte[] key = key(1);
    AesGcmCipher own = new AesGcmCipher(key);
    byte[] stored = own.encrypt(NUMBER);
    Arrays.fill(key, (byte) 0);

    assertThat(own.decrypt(stored)).isEqualTo(NUMBER);
  }

  private void assertFailsDecryption(byte[] stored) {
    assertThatExceptionOfType(DecryptionException.class)
        .isThrownBy(() -> cipher.decrypt(stored))
        .withMessageNotContainingAny(DIGITS);
  }

  static byte[] key(int seed) {
    byte[] key = new byte[32];
    Arrays.fill(key, (byte) seed);
    return key;
  }
}
