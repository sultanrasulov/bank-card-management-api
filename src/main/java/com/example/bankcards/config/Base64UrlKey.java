package com.example.bankcards.config;

import java.util.Base64;
import org.jspecify.annotations.Nullable;

/**
 * The one written form of a key: 32 bytes in base64url without padding, 43 characters. Java's
 * decoder accepts padding and ignores the two spare bits of the last character, so a key is taken
 * only when encoding its bytes gives back the very text: one key, one spelling.
 */
final class Base64UrlKey {

  static final String FORM = "32 bytes in base64url without padding, 43 characters";

  private static final int BYTES = 32;

  private Base64UrlKey() {}

  /** The key's bytes, or null when the secret is missing or not in the one written form. */
  static byte @Nullable [] decode(@Nullable Secret secret) {
    if (secret == null) {
      return null;
    }
    String text = secret.value();
    byte[] bytes;
    try {
      bytes = Base64.getUrlDecoder().decode(text);
    } catch (IllegalArgumentException notBase64Url) {
      return null;
    }
    boolean canonical =
        bytes.length == BYTES
            && Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(text);
    return canonical ? bytes : null;
  }
}
