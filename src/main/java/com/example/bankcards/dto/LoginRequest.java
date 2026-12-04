package com.example.bankcards.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * A username and a password, as the person typed them.
 *
 * @param username the name, in any case
 * @param password the password, before it is normalized
 */
public record LoginRequest(
    @Schema(example = "admin") @NotNull @ValidUsername String username,
    @Schema(example = "correct-horse-battery-staple") @NotNull @ValidPassword String password) {

  // Spring MVC writes the arguments it read at DEBUG; a password must never reach a log.
  @Override
  public String toString() {
    return "LoginRequest[hidden]";
  }
}
