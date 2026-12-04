package com.example.bankcards.security;

import java.time.Duration;

/**
 * A token the service issued.
 *
 * @param value the signed token, as the client sends it back
 * @param expiresIn how long it stays valid from now
 */
public record AccessToken(String value, Duration expiresIn) {

  @Override
  public String toString() {
    return "AccessToken[hidden]";
  }
}
