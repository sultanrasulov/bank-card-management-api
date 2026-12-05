package com.example.bankcards;

import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.CardNumber;
import com.example.bankcards.entity.ExpiryDate;
import com.example.bankcards.entity.IdempotencyKey;
import com.example.bankcards.entity.Money;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.PasswordHash;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Valid users and cards built through the domain's own factories, so a test states only what it
 * cares about. Each built object is new: its username, identifiers and card number differ from
 * every other's.
 */
public final class Builders {

  /** A moment with microseconds, as the clock gives them. */
  public static final Instant NOW = Instant.parse("2026-12-03T10:15:30.123456Z");

  /** The business date of {@link #NOW} in the bank's time zone. */
  public static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

  public static final String BIN = "400000";

  private static final AtomicInteger SEQUENCE = new AtomicInteger();

  private Builders() {}

  public static UserBuilder aUser() {
    return new UserBuilder();
  }

  public static CardBuilder aCard(User cardholder) {
    return new CardBuilder(cardholder);
  }

  /** A customer, active, registered at {@link #NOW}. */
  public static final class UserBuilder {

    private Username username = new Username("user" + SEQUENCE.incrementAndGet());
    private Role role = Role.USER;
    private PasswordHash passwordHash = new PasswordHash("{bcrypt}$2a$12$abcdefghijklmnopqrstuv");
    private Instant registeredAt = NOW;

    private UserBuilder() {}

    public UserBuilder username(String username) {
      this.username = new Username(username);
      return this;
    }

    public UserBuilder role(Role role) {
      this.role = role;
      return this;
    }

    /** A password the user can log in with, hashed by the encoder given, as the service does. */
    public UserBuilder password(Password password, PasswordEncoder encoder) {
      this.passwordHash =
          new PasswordHash(Objects.requireNonNull(encoder.encode(password.value()), "a hash"));
      return this;
    }

    public UserBuilder registeredAt(Instant registeredAt) {
      this.registeredAt = registeredAt;
      return this;
    }

    public User build() {
      return User.register(
          new UserId(UUID.randomUUID()), username, passwordHash, role, registeredAt);
    }
  }

  /** A card issued to the cardholder at {@link #NOW}, with 100.00 and the default expiry date. */
  public static final class CardBuilder {

    private final User cardholder;
    private @Nullable ExpiryDate expiryDate;
    private Money initialBalance = Money.parse("100.00");

    private CardBuilder(User cardholder) {
      this.cardholder = cardholder;
    }

    public CardBuilder expiryDate(ExpiryDate expiryDate) {
      this.expiryDate = expiryDate;
      return this;
    }

    public CardBuilder initialBalance(String amount) {
      this.initialBalance = Money.parse(amount);
      return this;
    }

    public Card build() {
      return cardholder.issueCard(
          new CardId(UUID.randomUUID()),
          new IdempotencyKey(UUID.randomUUID()),
          CardNumber.generate(BIN, new SplittableRandom(SEQUENCE.incrementAndGet())),
          expiryDate,
          initialBalance,
          NOW,
          TODAY);
    }
  }
}
