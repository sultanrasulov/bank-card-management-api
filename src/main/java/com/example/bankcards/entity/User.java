package com.example.bankcards.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** An account: an admin, who manages the bank, or a customer, who holds cards. */
@Entity
@Table(name = "users")
public class User {

  @Id
  @Column(updatable = false)
  private UserId id;

  @Column(updatable = false)
  private Username username;

  private PasswordHash passwordHash;

  @Enumerated(EnumType.STRING)
  private Role role;

  @Enumerated(EnumType.STRING)
  private UserStatus status;

  @Column(updatable = false)
  private RegisteredAt registeredAt;

  private PasswordChangedAt passwordChangedAt;

  // Null until the first save, so Spring Data persists a new user without reading it first.
  @Version private @Nullable Long version;

  /** For JPA only. */
  protected User() {}

  private User(
      UserId id,
      Username username,
      PasswordHash passwordHash,
      Role role,
      RegisteredAt registeredAt,
      PasswordChangedAt passwordChangedAt) {
    this.id = id;
    this.username = username;
    this.passwordHash = passwordHash;
    this.role = role;
    this.status = UserStatus.ACTIVE;
    this.registeredAt = registeredAt;
    this.passwordChangedAt = passwordChangedAt;
  }

  /** An admin registers a user, active from the start; the password counts as set now. */
  public static User register(
      UserId id, Username username, PasswordHash passwordHash, Role role, Instant now) {
    return new User(
        Objects.requireNonNull(id, "id"),
        Objects.requireNonNull(username, "username"),
        Objects.requireNonNull(passwordHash, "passwordHash"),
        Objects.requireNonNull(role, "role"),
        new RegisteredAt(now),
        new PasswordChangedAt(now));
  }

  /**
   * Issues this user a card. Only an active customer is issued one; the card checks its own expiry
   * date.
   */
  public Card issueCard(
      CardId cardId,
      IdempotencyKey idempotencyKey,
      CardNumber number,
      @Nullable ExpiryDate expiryDate,
      Money initialBalance,
      Instant now,
      LocalDate today) {
    if (role != Role.USER) {
      throw new DomainException(DomainCode.CARDHOLDER_NOT_CUSTOMER);
    }
    if (status != UserStatus.ACTIVE) {
      throw new DomainException(DomainCode.CARDHOLDER_NOT_ACTIVE);
    }
    return Card.issue(cardId, id, idempotencyKey, number, expiryDate, initialBalance, now, today);
  }

  /** Sets the role; setting the role the user has changes nothing. */
  public void changeRole(Role role) {
    this.role = Objects.requireNonNull(role, "role");
  }

  /** Sets a new password; tokens issued before {@code now} stop being accepted. */
  public void changePassword(PasswordHash passwordHash, Instant now) {
    Objects.requireNonNull(passwordHash, "passwordHash");
    PasswordChangedAt changedAt = new PasswordChangedAt(now);
    // Tokens issued before the last change stay refused only while this moment never moves back.
    if (changedAt.isBefore(passwordChangedAt)) {
      throw new IllegalArgumentException("A password cannot change before its last change");
    }
    this.passwordHash = passwordHash;
    this.passwordChangedAt = changedAt;
  }

  /** Suspends an active user; their cards stay as they are. */
  public void suspend() {
    if (status != UserStatus.ACTIVE) {
      throw new DomainException(DomainCode.INVALID_USER_STATUS_TRANSITION);
    }
    this.status = UserStatus.SUSPENDED;
  }

  /** Makes a suspended user active again. */
  public void reactivate() {
    if (status != UserStatus.SUSPENDED) {
      throw new DomainException(DomainCode.INVALID_USER_STATUS_TRANSITION);
    }
    this.status = UserStatus.ACTIVE;
  }

  public UserId id() {
    return id;
  }

  public Username username() {
    return username;
  }

  public PasswordHash passwordHash() {
    return passwordHash;
  }

  public Role role() {
    return role;
  }

  public UserStatus status() {
    return status;
  }

  public RegisteredAt registeredAt() {
    return registeredAt;
  }

  public PasswordChangedAt passwordChangedAt() {
    return passwordChangedAt;
  }

  /** Hibernate's count of committed changes; null before the first save. */
  public @Nullable Long version() {
    return version;
  }
}
