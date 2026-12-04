package com.example.bankcards.security;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserId;

/**
 * The caller of a request, as read from the database when its token was checked.
 *
 * @param id who the caller is
 * @param role what the caller may reach
 */
public record CurrentUser(UserId id, Role role) {}
