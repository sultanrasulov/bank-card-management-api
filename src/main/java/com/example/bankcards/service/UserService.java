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
  private final PasswordEncoder encoder;
  private final UuidV7Generator ids;
  private final Clock clock;

  public UserService(
      UserRepository users, PasswordEncoder encoder, UuidV7Generator ids, Clock clock) {
    this.users = users;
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

  private User save(Username username, Password password, Role role) {
    Instant now = clock.instant();
    PasswordHash hash = new PasswordHash(encoder.encode(password.value()));
    User user = User.register(new UserId(ids.next(now)), username, hash, role, now);
    users.save(user);
    afterCommit(user.id());
    return user;
  }

  // An event written before the commit would record a registration that a rollback undid.
  private static void afterCommit(UserId registered) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            audit
                .atInfo()
                .addKeyValue("event.action", "user.registered")
                .addKeyValue("user.target.id", registered.value().toString())
                .log("Registered a user");
          }
        });
  }
}
