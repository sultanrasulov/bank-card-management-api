package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.security.ThrottleSettings;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

@Tag("R4")
class ThrottleSettingsTest {

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(
              SettingsConfiguration.class, TimeConfiguration.class, ThrottleConfiguration.class)
          .withPropertyValues("bank.time-zone=Europe/Moscow")
          .withPropertyValues(BindingErrors.validKeys());

  @Test
  void theDefaultsAreFivePerPairFiftyPerAddressInFifteenMinutes() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(
            SettingsConfiguration.class, TimeConfiguration.class, ThrottleConfiguration.class)
        .withPropertyValues(
            "bank.card.encryption-key=" + BindingErrors.key(1),
            "bank.card.hash-key=" + BindingErrors.key(2),
            "bank.token.signing-key=" + BindingErrors.key(3))
        .withPropertyValues(BindingErrors.admin())
        .run(context ->
            assertThat(context.getBean(ThrottleSettings.class))
                .isEqualTo(new ThrottleSettings(5, 50, Duration.ofMinutes(15), 10_000)));
  }

  @ParameterizedTest
  @CsvSource({
    "pair-limit, 0, throttle.pairLimit:",
    "address-limit, 0, throttle.addressLimit:",
    "window, 999ms, throttle.window:",
    "max-entries, 1, throttle.maxEntries:"
  })
  void aSettingOutsideItsRangeStopsTheStart(String name, String value, String path) {
    runner
        .withPropertyValues("bank.throttle." + name + "=" + value)
        .run(context ->
            assertThat(BindingErrors.of(context)).singleElement().asString().startsWith(path));
  }
}
