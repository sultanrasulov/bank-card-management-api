package com.example.bankcards.config;

import com.example.bankcards.dto.ValidUsername;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.ZoneId;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The service's own settings, bound and validated together at startup, so a wrong value stops the
 * start instead of failing on the first request.
 *
 * @param timeZone the bank's time zone, in which a date such as a card's expiry is read
 * @param card the settings of card numbers
 * @param token the settings of access tokens
 * @param password the settings of password hashing
 * @param throttle the limits of failed logins
 * @param admin the first admin, registered at startup when no user has the name
 */
@ConfigurationProperties("bank")
@Validated
@DistinctKeys
record BankProperties(
    @NotNull ZoneId timeZone,
    @Valid @DefaultValue Card card,
    @Valid @DefaultValue Token token,
    @Valid @DefaultValue Passwords password,
    @Valid @DefaultValue Throttle throttle,
    @Valid @DefaultValue Admin admin) {

  /**
   * The keys that protect a card number. Created even when no property under {@code bank.card} is
   * set, so a missing key is reported by name like a malformed one.
   *
   * @param encryptionKey the key of the cipher that stores the number
   * @param hashKey the key of the hash that finds the number by equality
   */
  record Card(@NotNull @ValidKey Secret encryptionKey, @NotNull @ValidKey Secret hashKey) {}

  /**
   * The settings of the tokens the service issues and checks. Created even when no property under
   * {@code bank.token} is set, so a missing key is reported by name.
   *
   * @param signingKey the key that signs and verifies a token
   * @param ttl how long a token stays valid after it is issued; a setting may shorten the life of a
   *     token, never lengthen it past thirty minutes
   */
  record Token(
      @NotNull @ValidKey Secret signingKey,
      @NotNull @DurationMin(seconds = 1) @DurationMax(minutes = 30) Duration ttl) {}

  /**
   * How passwords are hashed.
   *
   * @param bcryptCost the BCrypt cost factor: each step doubles the work of one hash, at login and
   *     to whoever guesses a stolen hash
   */
  record Passwords(@Min(4) @Max(31) int bcryptCost) {}

  /**
   * How many attempts guessing gets, and how much the throttle remembers.
   *
   * @param pairLimit the attempts of one username from one address within the window
   * @param addressLimit the attempts of one address, across usernames, within the window
   * @param window how long an attempt counts
   * @param maxEntries the keys the throttle remembers at most; one login takes two
   */
  record Throttle(
      @Min(1) int pairLimit,
      @Min(1) int addressLimit,
      @NotNull @DurationMin(seconds = 1) Duration window,
      @Min(2) int maxEntries) {}

  /**
   * The first admin's credentials. Created even when no property under {@code bank.admin} is set,
   * so a missing one is reported by name.
   *
   * @param username the name the first admin logs in with
   * @param password the first admin's password, until an admin sets another
   */
  record Admin(
      @NotNull @ValidUsername String username, @NotNull @ValidPasswordSecret Secret password) {}
}
