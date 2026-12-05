package com.example.bankcards.security;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.repository.UserRepository;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns a token that passed its checks into the caller, reading the user on every request: the
 * token names only its user and the fingerprint of its password, so a change of role, a suspension
 * or a new password applies to the next request.
 */
final class CurrentUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

  private static final UUID NIL = new UUID(0, 0);

  private final UserRepository users;
  private final PasswordFingerprint fingerprints;

  CurrentUserConverter(UserRepository users, PasswordFingerprint fingerprints) {
    this.users = users;
    this.fingerprints = fingerprints;
  }

  @Override
  public AbstractAuthenticationToken convert(Jwt jwt) {
    UserId id = userId(jwt.getSubject());
    User user =
        users
            .findById(id)
            .orElseThrow(() -> new RefusedTokenException(TokenRefusal.UNKNOWN_USER, id));
    if (user.status() == UserStatus.SUSPENDED) {
      throw new RefusedTokenException(TokenRefusal.SUSPENDED, id);
    }
    String fingerprint =
        Objects.requireNonNull(
            jwt.getClaimAsString(PasswordFingerprint.CLAIM), "a validated token has pfp");
    if (!fingerprints.matches(fingerprint, user.passwordHash())) {
      throw new RefusedTokenException(TokenRefusal.REVOKED, id);
    }
    return authenticated(new CurrentUser(id, user.role()));
  }

  private static UserId userId(@Nullable String subject) {
    if (subject == null) {
      throw new RefusedTokenException(TokenRefusal.INVALID, null);
    }
    UUID value;
    try {
      value = UUID.fromString(subject);
    } catch (IllegalArgumentException notAUuid) {
      throw new RefusedTokenException(TokenRefusal.INVALID, null);
    }
    if (value.equals(NIL)) {
      throw new RefusedTokenException(TokenRefusal.INVALID, null);
    }
    return new UserId(value);
  }

  private static AbstractAuthenticationToken authenticated(CurrentUser caller) {
    return UsernamePasswordAuthenticationToken.authenticated(
        caller, null, List.of(new SimpleGrantedAuthority(authority(caller.role()))));
  }

  /** The authority Spring Security reads for a role. */
  static String authority(Role role) {
    return "ROLE_" + role.name();
  }
}
