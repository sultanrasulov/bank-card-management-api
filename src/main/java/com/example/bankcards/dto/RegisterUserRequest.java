package com.example.bankcards.dto;

import com.example.bankcards.entity.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * A new user, as an admin registers them.
 *
 * @param username the name the user logs in with, in any case
 * @param password the user's first password, known to the admin until the user changes it
 * @param role whether the user is an admin or a cardholder
 */
public record RegisterUserRequest(
    @Schema(example = "anna") @NotNull @ValidUsername String username,
    @Schema(example = "correct-horse-battery-staple") @NotNull @ValidPassword String password,
    @Schema(example = "USER") @NotNull Role role) {

  // Spring MVC writes the arguments it read at DEBUG; a password must never reach a log.
  @Override
  public String toString() {
    return "RegisterUserRequest[hidden]";
  }
}
