package com.example.bankcards.service;

import com.example.bankcards.entity.DomainCode;
import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.CardRepository;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.repository.UserSpecifications;
import com.example.bankcards.util.UuidV7Generator;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** The users of the bank, as an admin manages them. */
@Service
public class UserService {

  private static final Logger audit = LoggerFactory.getLogger("audit");

  private final UserRepository users;
  private final CardRepository cards;
  private final PasswordEncoder encoder;
  private final UuidV7Generator ids;
  private final Clock clock;

  public UserService(
      UserRepository users,
      CardRepository cards,
      PasswordEncoder encoder,
      UuidV7Generator ids,
      Clock clock) {
    this.users = users;
    this.cards = cards;
    this.encoder = encoder;
    this.ids = ids;
    this.clock = clock;
  }

  /**
   * Registers a user under a name no other user has. Two registrations of one name at once both
   * pass the check, and the unique index refuses the second at its commit.
   */
  @Transactional
  public User register(Username username, Password password, Role role) {
    if (users.existsByUsername(username)) {
      throw new DomainException(DomainCode.DUPLICATE_USERNAME);
    }
    return save(username, password, role);
  }

  /**
   * Registers the first admin, unless a user already has the name: that user, whatever its role or
   * status now, is left as an admin made it.
   */
  @Transactional
  public void registerFirstAdmin(Username username, Password password) {
    if (!users.existsByUsername(username)) {
      save(username, password, Role.ADMIN);
    }
  }

  /** The user with the identifier. */
  @Transactional(readOnly = true)
  public User user(UserId id) {
    return users.findById(id).orElseThrow(() -> new DomainException(DomainCode.USER_NOT_FOUND));
  }

  /** A page of users, narrowed by each filter given. */
  @Transactional(readOnly = true)
  public Page<User> users(
      @Nullable Role role,
      @Nullable UserStatus status,
      Username.@Nullable Prefix usernamePrefix,
      Pageable pageable) {
    List<Specification<User>> filters = new ArrayList<>();
    if (role != null) {
      filters.add(UserSpecifications.hasRole(role));
    }
    if (status != null) {
      filters.add(UserSpecifications.hasStatus(status));
    }
    if (usernamePrefix != null) {
      filters.add(UserSpecifications.usernameStartsWith(usernamePrefix));
    }
    return users.findAll(Specification.allOf(filters), pageable);
  }

  /**
   * Sets a user's role. The role the user has is set again without any check. An admin demotes no
   * one but another admin, and never the last active one; a customer who holds an open card is not
   * promoted, since only customers hold cards.
   */
  @Transactional
  public User changeRole(UserId caller, UserId target, Role role) {
    User user = toChange(target);
    if (user.role() == role) {
      return user;
    }
    if (user.role() == Role.ADMIN) {
      refuseSelf(caller, target);
      keepAnotherActiveAdmin(user);
    } else if (cards.existsByCardholderIdAndClosedAtIsNull(target)) {
      throw new DomainException(DomainCode.USER_HOLDS_CARDS);
    }
    user.changeRole(role);
    afterCommit(() ->
        event("user.role_changed", target)
            .addKeyValue("user.target.roles", role.name())
            .log("Changed a user's role"));
    return user;
  }

  /**
   * Sets another user's password, which ends every token issued to them before. An admin sets their
   * own password only by giving the current one.
   */
  @Transactional
  public void resetPassword(UserId caller, UserId target, Password password) {
    Instant now = clock.instant();
    User user = toChange(target);
    refuseSelf(caller, target);
    user.changePassword(new PasswordHash(encoder.encode(password.value())), now);
    afterCommit(() -> event("password.reset", target).log("Reset a user's password"));
  }

  /** Suspends another user, which ends their tokens at once; the last active admin stays. */
  @Transactional
  public User suspend(UserId caller, UserId target) {
    User user = toChange(target);
    refuseSelf(caller, target);
    keepAnotherActiveAdmin(user);
    user.suspend();
    afterCommit(() -> event("user.suspended", target).log("Suspended a user"));
    return user;
  }

  /** Makes a suspended user active again. */
  @Transactional
  public User reactivate(UserId target) {
    User user = toChange(target);
    user.reactivate();
    afterCommit(() -> event("user.reactivated", target).log("Reactivated a user"));
    return user;
  }

  /**
   * Changes the caller's own password, given the current one, which ends every token issued before,
   * the caller's included.
   */
  @Transactional
  public void changeOwnPassword(UserId caller, Password current, Password next) {
    Instant now = clock.instant();
    User user =
        users.findById(caller).orElseThrow(() -> new DomainException(DomainCode.USER_NOT_FOUND));
    if (!encoder.matches(current.value(), user.passwordHash().value())) {
      throw new DomainException(DomainCode.WRONG_CURRENT_PASSWORD);
    }
    user.changePassword(new PasswordHash(encoder.encode(next.value())), now);
    afterCommit(() -> event("password.changed", caller).log("Changed their own password"));
  }

  private User toChange(UserId target) {
    return users
        .findToChangeById(target)
        .orElseThrow(() -> new DomainException(DomainCode.USER_NOT_FOUND));
  }

  private static void refuseSelf(UserId caller, UserId target) {
    if (caller.equals(target)) {
      throw new DomainException(DomainCode.SELF_MODIFICATION);
    }
  }

  // Which rows the lock returns decides, never fields read before the lock: a change committed
  // meanwhile, such as another admin's demotion, shows only in the rows that come back. The
  // target's own fields only choose whether to lock; a change to the target meanwhile fails its
  // version at commit.
  private void keepAnotherActiveAdmin(User user) {
    if (user.role() != Role.ADMIN || user.status() != UserStatus.ACTIVE) {
      return;
    }
    boolean another =
        users.lockActiveAdmins().stream().anyMatch(admin -> !admin.id().equals(user.id()));
    if (!another) {
      throw new DomainException(DomainCode.LAST_ACTIVE_ADMIN);
    }
  }

  private User save(Username username, Password password, Role role) {
    Instant now = clock.instant();
    PasswordHash hash = new PasswordHash(encoder.encode(password.value()));
    User user = User.register(new UserId(ids.next(now)), username, hash, role, now);
    users.save(user);
    afterCommit(() -> event("user.registered", user.id()).log("Registered a user"));
    return user;
  }

  private static LoggingEventBuilder event(String action, UserId target) {
    return audit
        .atInfo()
        .addKeyValue("event.action", action)
        .addKeyValue("user.target.id", target.value().toString());
  }

  // An event written before the commit would record a change that a rollback undid.
  private static void afterCommit(Runnable event) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            event.run();
          }
        });
  }
}
