package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.crypto.password.PasswordEncoder;

@Tag("R16")
class PasswordSettingsTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SettingsConfiguration.class, PasswordConfiguration.class)
          .withPropertyValues("bank.time-zone=Europe/Moscow")
          .withPropertyValues(BindingErrors.validKeys());

  @Test
  void theDefaultEncoderWritesBcryptHashesOfCostTwelve() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(SettingsConfiguration.class, PasswordConfiguration.class)
        .withPropertyValues(
            "bank.card.encryption-key=" + BindingErrors.key(1),
            "bank.card.hash-key=" + BindingErrors.key(2),
            "bank.token.signing-key=" + BindingErrors.key(3))
        .withPropertyValues(BindingErrors.admin())
        .run(context ->
            assertThat(context.getBean(PasswordEncoder.class).encode("a-password-of-length"))
                .startsWith("{bcrypt}$2a$12$"));
  }

  @Test
  void theCostIsTheConfiguredOne() {
    runner
        .withPropertyValues("bank.password.bcrypt-cost=5")
        .run(context ->
            assertThat(context.getBean(PasswordEncoder.class).encode("a-password-of-length"))
                .startsWith("{bcrypt}$2a$05$"));
  }

  @ParameterizedTest
  @ValueSource(ints = {3, 32})
  void aCostOutsideFourToThirtyOneStopsTheStart(int cost) {
    runner
        .withPropertyValues("bank.password.bcrypt-cost=" + cost)
        .run(context ->
            assertThat(BindingErrors.of(context))
                .singleElement()
                .asString()
                .startsWith("password.bcryptCost:"));
  }
}
