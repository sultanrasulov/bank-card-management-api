package com.example.bankcards.dto;

import jakarta.validation.constraints.NotNull;

/**
 * A username and a password, as the person typed them.
 *
 * @param username the name, in any case
 * @param password the password, before it is normalized
 */
public record LoginRequest(
    @NotNull @ValidUsername String username, @NotNull @ValidPassword String password) {

  // Spring MVC writes the arguments it read at DEBUG; a password must never reach a log.
  @Override
  public String toString() {
    return "LoginRequest[hidden]";
  }
}
