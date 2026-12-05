package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.entity.PasswordHash;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R4")
class PasswordFingerprintTest {

  private static final PasswordHash HASH =
      new PasswordHash("{bcrypt}$2a$12$abcdefghijklmnopqrstuv");

  private final PasswordFingerprint fingerprints = new PasswordFingerprint(counting(32));

  // Computed outside the JDK, with Python's hmac: the key derived from the signing key under its
  // label, then the first 16 bytes of the digest of the hash, in base64url without padding.
  @Test
  void theFingerprintIsADigestOfTheHashUnderAKeyDerivedFromTheSigningKey() {
    assertThat(fingerprints.of(HASH)).isEqualTo("pOUjg8EwuRKjgQP8dpbf9A");
  }

  @Test
  void anotherHashHasAnotherFingerprint() {
    PasswordHash another = new PasswordHash("{bcrypt}$2a$12$abcdefghijklmnopqrstuw");

    assertThat(fingerprints.of(another)).isNotEqualTo(fingerprints.of(HASH));
  }

  @Test
  void onlyTheFingerprintOfTheHashMatchesIt() {
    assertThat(fingerprints.matches(fingerprints.of(HASH), HASH)).isTrue();
    assertThat(fingerprints.matches("pOUjg8EwuRKjgQP8dpbf9B", HASH)).isFalse();
    assertThat(fingerprints.matches("pOUjg8EwuRKjgQP8dpbf9", HASH)).isFalse();
    assertThat(fingerprints.matches("", HASH)).isFalse();
  }

  private static byte[] counting(int length) {
    byte[] bytes = new byte[length];
    for (int i = 0; i < length; i++) {
      bytes[i] = (byte) i;
    }
    return bytes;
  }
}
