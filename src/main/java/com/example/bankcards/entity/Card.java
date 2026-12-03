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
      IssuedAt issuedAt) {
    this.id = id;
    this.cardholderId = cardholderId;
    this.idempotencyKey = idempotencyKey;
    this.number = number;
    this.lastFour = number.lastFour();
    this.expiryDate = expiryDate;
    this.state = CardState.ACTIVE;
    this.initialBalance = initialBalance;
    this.balance = initialBalance;
    this.issuedAt = issuedAt;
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
        new IssuedAt(now));
  }

  /**
   * The state, unless the expiry date has passed on {@code today}: then expired, over blocked too.
   */
  public CardStatus status(LocalDate today) {
    if (expiryDate.isExpiredOn(today)) {
      return CardStatus.EXPIRED;
    }
    // Exhaustive, so a new state does not compile until it names its status.
    return switch (state) {
      case ACTIVE -> CardStatus.ACTIVE;
      case BLOCKED -> CardStatus.BLOCKED;
    };
  }

  public void block(LocalDate today) {
    if (status(today) != CardStatus.ACTIVE) {
      throw new DomainException(DomainCode.CARD_NOT_ACTIVE);
    }
    this.state = CardState.BLOCKED;
  }

  public void activate(LocalDate today) {
    if (status(today) != CardStatus.BLOCKED) {
      throw new DomainException(DomainCode.CARD_NOT_BLOCKED);
    }
    this.state = CardState.ACTIVE;
  }

  /**
   * Every check of a debit, with no change, so a transfer checks both cards before it moves money.
   */
  public void requireDebitable(Money amount, LocalDate today) {
    requireMovable(amount, today);
    if (amount.compareTo(balance) > 0) {
      throw new DomainException(DomainCode.INSUFFICIENT_FUNDS);
    }
  }

  /**
   * Every check of a credit, with no change; the limit is asked, never reached by a failing sum.
   */
  public void requireCreditable(Money amount, LocalDate today) {
    requireMovable(amount, today);
    if (!balance.canAdd(amount)) {
      throw new DomainException(DomainCode.BALANCE_LIMIT_EXCEEDED);
    }
  }

  public void debit(Money amount, LocalDate today) {
    requireDebitable(amount, today);
    this.balance = balance.minus(amount);
  }

  public void credit(Money amount, LocalDate today) {
    requireCreditable(amount, today);
    this.balance = balance.plus(amount);
  }

  /**
   * Closes the card in any status once its balance is zero. A closed card is never loaded for an
   * operation, so closing one again is a defect.
   */
  public void close(Instant now) {
    if (closedAt != null) {
      throw new IllegalStateException("The card is already closed");
    }
    ClosedAt closed = new ClosedAt(now);
    if (closed.isBefore(issuedAt)) {
      throw new IllegalArgumentException("A card cannot close before its issue");
    }
    if (!balance.isZero()) {
      throw new DomainException(DomainCode.CARD_HAS_BALANCE);
    }
    this.closedAt = closed;
  }

  /**
   * Whether a request repeats the one that issued this card: the same cardholder and initial
   * balance, and no expiry date or the same one.
   */
  public boolean sameIssue(
      UserId cardholderId, Money initialBalance, @Nullable ExpiryDate expiryDate) {
    return this.cardholderId.equals(cardholderId)
        && this.initialBalance.equals(initialBalance)
        && (expiryDate == null || this.expiryDate.equals(expiryDate));
  }

  // An amount is checked before the card, as the request's own fault comes first.
  private void requireMovable(Money amount, LocalDate today) {
    if (!amount.isPositive()) {
      throw new DomainException(DomainCode.NON_POSITIVE_TRANSFER_AMOUNT);
    }
    if (status(today) != CardStatus.ACTIVE) {
      throw new DomainException(DomainCode.CARD_NOT_ACTIVE);
    }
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
