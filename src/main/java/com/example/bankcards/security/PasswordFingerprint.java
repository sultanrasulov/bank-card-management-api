package com.example.bankcards.security;

import com.example.bankcards.entity.PasswordHash;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * A short keyed digest of a user's password hash, which every token issued to the user carries.
 * Setting a password, the same one too, stores a new hash, since each hash has its own salt, so no
 * token issued before matches it any more: revocation is exact and reads no clock. Without the key
 * the digest tells nothing of the hash.
 */
public final class PasswordFingerprint {

  /** The claim of the token that carries the fingerprint. */
  public static final String CLAIM = "pfp";

  private static final String ALGORITHM = "HmacSHA256";
  // 128 bits, far beyond guessing, in 22 characters of the token.
  private static final int LENGTH = 16;
  // The signing key's second use goes through a key derived under a label, so no key serves two
  // purposes as it is.
  private static final byte[] LABEL = "password-fingerprint".getBytes(StandardCharsets.US_ASCII);

  private final SecretKeySpec key;

  public PasswordFingerprint(byte[] signingKey) {
    this.key = new SecretKeySpec(hmac(new SecretKeySpec(signingKey, ALGORITHM), LABEL), ALGORITHM);
  }

  /** The fingerprint of the hash, as a token carries it. */
  public String of(PasswordHash hash) {
    byte[] digest = hmac(key, hash.value().getBytes(StandardCharsets.UTF_8));
    return Base64.getUrlEncoder().withoutPadding().encodeToString(Arrays.copyOf(digest, LENGTH));
  }

  /** Whether the claim is the fingerprint of the hash, compared in constant time. */
  boolean matches(String claim, PasswordHash hash) {
    return MessageDigest.isEqual(
        claim.getBytes(StandardCharsets.UTF_8), of(hash).getBytes(StandardCharsets.UTF_8));
  }

  // A Mac is not thread-safe and this object is shared, so every call gets its own.
  private static byte[] hmac(SecretKeySpec key, byte[] text) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(key);
      return mac.doFinal(text);
    } catch (GeneralSecurityException e) {
      // Every JDK provides HmacSHA256 and accepts any key for it.
      throw new IllegalStateException("HMAC-SHA256 is unavailable", e);
    }
  }
}
