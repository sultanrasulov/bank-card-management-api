package com.example.bankcards.config;

import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The service's own settings, bound and validated together at startup, so a wrong value stops the
 * start instead of failing on the first request.
 *
 * @param timeZone the bank's time zone, in which a date such as a card's expiry is read
 */
@ConfigurationProperties("bank")
@Validated
record BankProperties(@NotNull ZoneId timeZone) {}
