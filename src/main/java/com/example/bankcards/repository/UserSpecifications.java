package com.example.bankcards.repository;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import org.springframework.data.jpa.domain.Specification;

/** The filters of the list of users, combined with {@code and}. */
public final class UserSpecifications {

  private static final char ESCAPE = '\\';

  private UserSpecifications() {}

  public static Specification<User> hasRole(Role role) {
    return (user, query, builder) -> builder.equal(user.get("role"), role);
  }

  public static Specification<User> hasStatus(UserStatus status) {
    return (user, query, builder) -> builder.equal(user.get("status"), status);
  }

  /**
   * Users whose name starts with the prefix. A name may hold {@code _}, a wildcard of {@code LIKE},
   * so the prefix's wildcards are escaped and {@code a_b} does not find {@code axb}.
   */
  public static Specification<User> usernameStartsWith(Username.Prefix prefix) {
    String pattern = escaped(prefix.value()) + "%";
    return (user, query, builder) ->
        builder.like(user.get("username").as(String.class), pattern, ESCAPE);
  }

  // The escape character first, so the escapes added after it are not escaped again.
  static String escaped(String text) {
    return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
