package com.example.bankcards.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.jspecify.annotations.Nullable;

/** A bank card: its number, its cardholder, its expiry date, its state and its balance. */
@Entity
@Table(name = "cards")
public class Card {

  @Id
  @Column(updatable = false)
  private CardId id;

  @Column(updatable = false)
  private UserId cardholderId;

  @Column(updatable = false)
  private IdempotencyKey idempotencyKey;

  // Encrypted by a converter that applies itself: the domain names no cipher.
  @Column(name = "number_ciphertext", updatable = false)
  private CardNumber number;

  // The column is char(4), which Hibernate would not accept for a String otherwise.
  @Column(updatable = false)
  @JdbcTypeCode(Types.CHAR)
  private String lastFour;

  @Column(updatable = false)
  private ExpiryDate expiryDate;

  @Enumerated(EnumType.STRING)
  private CardState state;

  @Column(updatable = false)
  private Money initialBalance;

  private Money balance;

  @Column(updatable = false)
  private IssuedAt issuedAt;

  private @Nullable ClosedAt closedAt;

  // Null until the first save, so Spring Data persists a new card without reading it first.
  @Version private @Nullable Long version;

  /** For JPA only. */
  protected Card() {}

  private Card(
      CardId id,
      UserId cardholderId,
      IdempotencyKey idempotencyKey,
      CardNumber number,
      ExpiryDate expiryDate,
      Money initialBalance,
      Instant now) {
    this.id = id;
    this.cardholderId = cardholderId;
    this.idempotencyKey = idempotencyKey;
    this.number = number;
    this.lastFour = number.lastFour();
    this.expiryDate = expiryDate;
    this.state = CardState.ACTIVE;
    this.initialBalance = initialBalance;
    this.balance = initialBalance;
    this.issuedAt = new IssuedAt(now);
  }

  /**
   * Only the cardholder issues a card, after its own checks. Without an expiry date the card gets
   * the default of the issue day; one before the current month is refused.
   */
  static Card issue(
      CardId id,
      UserId cardholderId,
      IdempotencyKey idempotencyKey,
      CardNumber number,
      @Nullable ExpiryDate expiryDate,
      Money initialBalance,
      Instant now,
      LocalDate today) {
    ExpiryDate expiry = expiryDate == null ? ExpiryDate.defaultFor(today) : expiryDate;
    if (expiry.isExpiredOn(today)) {
      throw new DomainException(DomainCode.EXPIRY_DATE_IN_PAST);
    }
    return new Card(
        Objects.requireNonNull(id, "id"),
        Objects.requireNonNull(cardholderId, "cardholderId"),
        Objects.requireNonNull(idempotencyKey, "idempotencyKey"),
        Objects.requireNonNull(number, "number"),
        expiry,
        Objects.requireNonNull(initialBalance, "initialBalance"),
        Objects.requireNonNull(now, "now"));
  }

  public boolean isHeldBy(UserId userId) {
    return cardholderId.equals(userId);
  }

  public CardId id() {
    return id;
  }

  public UserId cardholderId() {
    return cardholderId;
  }

  public IdempotencyKey idempotencyKey() {
    return idempotencyKey;
  }

  public CardNumber number() {
    return number;
  }

  public String lastFour() {
    return lastFour;
  }

  public ExpiryDate expiryDate() {
    return expiryDate;
  }

  public CardState state() {
    return state;
  }

  public Money initialBalance() {
    return initialBalance;
  }

  public Money balance() {
    return balance;
  }

  public IssuedAt issuedAt() {
    return issuedAt;
  }

  public Optional<ClosedAt> closedAt() {
    return Optional.ofNullable(closedAt);
  }

  /** Hibernate's count of committed changes; null before the first save. */
  public @Nullable Long version() {
    return version;
  }
}
