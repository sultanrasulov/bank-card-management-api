package com.example.bankcards.util;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HMAC-SHA256 under a secret key: equal texts give equal hashes, and no one without the key can
 * compute one.
 */
public final class KeyedHash {

  private static final String ALGORITHM = "HmacSHA256";

  private final SecretKeySpec key;

  public KeyedHash(byte[] key) {
    this.key = new SecretKeySpec(Keys.copyOf(key), ALGORITHM);
  }

  // A Mac is not thread-safe and this object is shared, so every call gets its own.
  public byte[] hash(String text) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
    } catch (GeneralSecurityException e) {
      // Every JDK provides HmacSHA256 and accepts any key for it.
      throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
    }
  }
}
