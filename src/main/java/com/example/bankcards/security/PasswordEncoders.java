package com.example.bankcards.security;

import java.util.Map;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Builds the encoder of passwords. */
public final class PasswordEncoders {

  private static final String BCRYPT = "bcrypt";

  private PasswordEncoders() {}

  /**
   * BCrypt at the cost given, behind a delegating encoder, so every hash names its algorithm and a
   * stronger one can follow as a new prefix. Assembled here because the library's factory fixes the
   * cost at 10.
   */
  public static PasswordEncoder bcrypt(int cost) {
    return new DelegatingPasswordEncoder(BCRYPT, Map.of(BCRYPT, new BCryptPasswordEncoder(cost)));
  }
}
