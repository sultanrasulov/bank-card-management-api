package com.example.bankcards.util;

import java.io.Serial;

/**
 * A stored value failed decryption: it was changed, cut short, written under an unknown key
 * version, or encrypted with another key. Unchecked, since no caller can recover from it.
 */
public final class DecryptionException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  DecryptionException() {
    super("The stored value fails decryption");
  }

  DecryptionException(Throwable cause) {
    super("The stored value fails decryption", cause);
  }
}
