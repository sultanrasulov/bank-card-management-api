package com.example.bankcards.util;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM. A stored value is the key-version byte, a fresh 96-bit nonce and the ciphertext with
 * its 128-bit tag. The version byte is associated data, so the tag covers the whole value.
 */
public final class AesGcmCipher {

  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final byte KEY_VERSION = 1;
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;
  private static final int HEADER_BYTES = 1 + NONCE_BYTES;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  public AesGcmCipher(byte[] key) {
    this.key = new SecretKeySpec(Keys.copyOf(key), "AES");
  }

  public byte[] encrypt(String text) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    byte[] sealed = doFinal(Cipher.ENCRYPT_MODE, nonce, text.getBytes(StandardCharsets.UTF_8));
    return ByteBuffer.allocate(HEADER_BYTES + sealed.length)
        .put(KEY_VERSION)
        .put(nonce)
        .put(sealed)
        .array();
  }

  public String decrypt(byte[] stored) {
    if (stored.length < HEADER_BYTES + TAG_BITS / Byte.SIZE || stored[0] != KEY_VERSION) {
      throw new DecryptionException();
    }
    byte[] nonce = Arrays.copyOfRange(stored, 1, HEADER_BYTES);
    byte[] sealed = Arrays.copyOfRange(stored, HEADER_BYTES, stored.length);
    return new String(doFinal(Cipher.DECRYPT_MODE, nonce, sealed), StandardCharsets.UTF_8);
  }

  // A Cipher is not thread-safe and this object is shared, so every call gets its own.
  private byte[] doFinal(int mode, byte[] nonce, byte[] input) {
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(new byte[] {KEY_VERSION});
      return cipher.doFinal(input);
    } catch (AEADBadTagException e) {
      throw new DecryptionException(e);
    } catch (GeneralSecurityException e) {
      // Every JDK provides AES/GCM and accepts a 32-byte key and a 12-byte nonce.
      throw new IllegalStateException("AES-GCM is unavailable", e);
    }
  }
}
