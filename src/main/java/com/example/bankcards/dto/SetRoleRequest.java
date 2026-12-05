package com.example.bankcards.dto;

import com.example.bankcards.entity.Role;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * The role an admin sets on a user.
 *
 * @param role whether the user is an admin or a cardholder
 */
public record SetRoleRequest(@Schema(example = "ADMIN") @NotNull Role role) {}
