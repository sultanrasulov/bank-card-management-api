package com.example.bankcards.dto;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * A user, as an admin sees them; the password is never part of it.
 *
 * @param id the user's identifier
 * @param username the name the user logs in with, in lower case
 * @param role whether the user is an admin or a cardholder
 * @param status whether the user may log in
 * @param registeredAt when the user was registered
 */
public record UserResponse(
    UUID id,
    @Schema(example = "anna") String username,
    Role role,
    UserStatus status,
    Instant registeredAt) {}
