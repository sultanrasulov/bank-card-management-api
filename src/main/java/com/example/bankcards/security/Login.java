package com.example.bankcards.security;

import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Logs a user in with a username and a password, and issues the token. An unknown username, a wrong
 * password and a suspended user fail alike, after the same work: one password check, against a
 * dummy hash when no user has the name. The throttle reserves the attempt before that check, so a
 * refused attempt costs no hash.
 */
public final class Login {

  private final DaoAuthenticationProvider provider;
  private final AttemptThrottle throttle;
  private final TokenIssuer issuer;
  private final Clock clock;

  /**
   * @param users reads a user by name
   * @param encoder checks a password against its hash
   * @param throttle counts the attempts of a username and of an address
   * @param issuer issues the token of a user who logged in
   * @param clock the time the token is issued at
   */
  public Login(
      Function<Username, Optional<User>> users,
      PasswordEncoder encoder,
      AttemptThrottle throttle,
      TokenIssuer issuer,
      Clock clock) {
    this.provider = provider(users, encoder);
    this.throttle = throttle;
    this.issuer = issuer;
    this.clock = clock;
  }

  /**
   * The token of the user with this name and password.
   *
   * @param address the client's address, as the socket gives it
   * @throws TooManyAttemptsException when the username from this address, or the address, has used
   *     its attempts
   * @throws BadCredentialsException when no active user has this name and password
   */
  public AccessToken logIn(Username username, Password password, String address) {
    AttemptThrottle.LoginAttempt reserved;
    try {
      reserved = throttle.reserveLogin(username, address);
    } catch (TooManyAttemptsException refused) {
      SecurityAudit.loginThrottled(refused.reason());
      throw refused;
    }
    UsernamePasswordAuthenticationToken attempt =
        UsernamePasswordAuthenticationToken.unauthenticated(username.value(), password.value());
    Account account;
    try {
      Object principal =
          Objects.requireNonNull(provider.authenticate(attempt), "an authentication")
              .getPrincipal();
      account = (Account) Objects.requireNonNull(principal, "an account");
    } catch (InternalAuthenticationServiceException failure) {
      throttle.release(reserved);
      throw unwrapped(failure);
    } catch (AuthenticationException failure) {
      UserId user = failure instanceof FailedLoginException failed ? failed.user() : null;
      SecurityAudit.loginFailed(user);
      throw new FailedLoginException(user);
    }
    throttle.succeeded(reserved);
    AccessToken token =
        issuer.issue(account.id(), new PasswordHash(account.hash()), clock.instant());
    SecurityAudit.loginSucceeded(account.id());
    return token;
  }

  // Built once: the provider hashes its dummy password at the first unknown username and keeps it.
  private static DaoAuthenticationProvider provider(
      Function<Username, Optional<User>> users, PasswordEncoder encoder) {
    DaoAuthenticationProvider provider =
        new PasswordFirstProvider(name ->
            users
                .apply(new Username(name))
                .map(Account::of)
                .orElseThrow(() -> new UsernameNotFoundException("No user has this name")));
    provider.setPasswordEncoder(encoder);
    // The default checks would refuse a suspended user before the password, faster than a wrong
    // password and to anyone, so the status is checked only after a right one.
    provider.setPreAuthenticationChecks(account -> {});
    provider.setPostAuthenticationChecks(account -> {
      Account checked = (Account) account;
      if (checked.status() == UserStatus.SUSPENDED) {
        throw new FailedLoginException(checked.id());
      }
    });
    return provider;
  }

  // The provider wraps a failure to read the user, such as a database that does not answer; that
  // is a fault of the service, never a wrong password.
  private static RuntimeException unwrapped(InternalAuthenticationServiceException failure) {
    return failure.getCause() instanceof RuntimeException cause
        ? cause
        : new IllegalStateException("The login could not read the user", failure);
  }

  /** Names the user whose password was wrong, which the library's own exception does not. */
  private static final class PasswordFirstProvider extends DaoAuthenticationProvider {

    PasswordFirstProvider(UserDetailsService accounts) {
      super(accounts);
    }

    @Override
    protected void additionalAuthenticationChecks(
        UserDetails account, UsernamePasswordAuthenticationToken attempt) {
      try {
        super.additionalAuthenticationChecks(account, attempt);
      } catch (BadCredentialsException wrongPassword) {
        throw new FailedLoginException(((Account) account).id());
      }
    }
  }

  /** What login reads of a user, in the form the provider takes. */
  private record Account(UserId id, String username, String hash, UserStatus status)
      implements UserDetails {

    static Account of(User user) {
      return new Account(
          user.id(), user.username().value(), user.passwordHash().value(), user.status());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
      // The role is read again on every request, never carried by the token.
      return List.of();
    }

    @Override
    public @Nullable String getPassword() {
      return hash;
    }

    @Override
    public String getUsername() {
      return username;
    }

    @Override
    public String toString() {
      return "Account[" + id.value() + "]";
    }
  }
}
