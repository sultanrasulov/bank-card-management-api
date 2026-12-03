package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SettingsConfigurationTest {

  // Valid card keys, which every start now needs.
  private static final String[] CARD_KEYS = {
    "bank.card.encryption-key=" + CardKeysTest.key(1), "bank.card.hash-key=" + CardKeysTest.key(2)
  };

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SettingsConfiguration.class, TimeConfiguration.class)
          .withPropertyValues("bank.time-zone=Europe/Moscow")
          .withPropertyValues(CARD_KEYS);

  @Test
  void aDevelopmentValueStopsTheStartWithoutAProfile() {
    runner
        .withPropertyValues("bank.token.signing-key=dev-only-signing-key")
        .run(context ->
            assertThat(context)
                .hasFailed()
                .getFailure()
                .hasMessageContaining("bank.token.signing-key")
                .hasMessageNotContaining("dev-only-signing-key"));
  }

  @Test
  void theComposedDatabasePasswordIsRefusedWithoutAProfile() {
    runner
        .withPropertyValues("spring.datasource.password=dev-only-database-password")
        .run(context ->
            assertThat(context)
                .hasFailed()
                .getFailure()
                .hasMessageContaining("spring.datasource.password")
                .hasMessageNotContaining("dev-only-database-password"));
  }

  @Test
  void aDevelopmentValuePassesInTheDevProfile() {
    runner
        .withPropertyValues(
            "spring.profiles.active=dev", "bank.token.signing-key=dev-only-signing-key")
        .run(context -> assertThat(context).hasNotFailed());
  }

  @Test
  void severalDevelopmentValuesAreReportedInOneFailure() {
    runner
        .withPropertyValues(
            "spring.datasource.password=dev-only-database-password",
            "bank.card.hash-key=dev-only-hash-key")
        .run(context ->
            assertThat(context)
                .hasFailed()
                .getFailure()
                .hasMessageContainingAll("spring.datasource.password", "bank.card.hash-key"));
  }

  @Test
  void anUnknownTimeZoneStopsTheStart() {
    runner
        .withPropertyValues("bank.time-zone=Mars/Olympus_Mons")
        .run(context ->
            assertThat(context).hasFailed().getFailure().hasStackTraceContaining("bank.time-zone"));
  }

  @Test
  void aMissingTimeZoneStopsTheStart() {
    new ApplicationContextRunner()
        .withUserConfiguration(SettingsConfiguration.class)
        .run(context ->
            assertThat(context).hasFailed().getFailure().hasStackTraceContaining("timeZone"));
  }

  @Test
  void theTimeZoneDefaultsToMoscow() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(SettingsConfiguration.class)
        .withPropertyValues(CARD_KEYS)
        .run(context ->
            assertThat(context.getBean(BankProperties.class).timeZone())
                .isEqualTo(ZoneId.of("Europe/Moscow")));
  }

  @Test
  void theClockIsUtcAndTicksInMicroseconds() {
    runner.run(context ->
        assertThat(context.getBean(Clock.class))
            .isEqualTo(Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS))));
  }
}
