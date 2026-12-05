package com.example.bankcards.dto;

import com.example.bankcards.entity.User;

/** Writes a user as the API shows it. */
public final class UserMapper {

  private UserMapper() {}

  public static UserResponse toResponse(User user) {
    return new UserResponse(
        user.id().value(),
        user.username().value(),
        user.role(),
        user.status(),
        user.registeredAt().value());
  }
}
