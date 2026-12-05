package com.example.bankcards.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * The password an admin sets on another user.
 *
 * @param password the new password, known to the admin until the user changes it
 */
public record SetPasswordRequest(
    @Schema(example = "correct-horse-battery-staple") @NotNull @ValidPassword String password) {

  // Spring MVC writes the arguments it read at DEBUG; a password must never reach a log.
  @Override
  public String toString() {
    return "SetPasswordRequest[hidden]";
  }
}
