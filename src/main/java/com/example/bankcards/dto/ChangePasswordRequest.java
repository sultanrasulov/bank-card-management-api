package com.example.bankcards.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * A user's change of their own password.
 *
 * @param currentPassword the password the user has now
 * @param newPassword the password that replaces it
 */
public record ChangePasswordRequest(
    @Schema(example = "correct-horse-battery-staple") @NotNull @ValidPassword
        String currentPassword,
    @Schema(example = "staple-battery-horse-correct") @NotNull @ValidPassword String newPassword) {

  // Spring MVC writes the arguments it read at DEBUG; a password must never reach a log.
  @Override
  public String toString() {
    return "ChangePasswordRequest[hidden]";
  }
}
