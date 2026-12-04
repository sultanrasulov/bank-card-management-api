package com.example.bankcards.config;

import jakarta.validation.Valid;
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
 */
@ConfigurationProperties("bank")
@Validated
@DistinctKeys
record BankProperties(
    @NotNull ZoneId timeZone, @Valid @DefaultValue Card card, @Valid @DefaultValue Token token) {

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
}
