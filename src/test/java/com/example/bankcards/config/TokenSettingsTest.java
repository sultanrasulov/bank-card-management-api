package com.example.bankcards.config;

import static com.example.bankcards.config.BindingErrors.key;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

@Tag("R4")
class TokenSettingsTest {

  private static final String ENCRYPTION_KEY = key(1);
  private static final String HASH_KEY = key(2);
  private static final String SIGNING_KEY = key(3);
  private static final String FORM = "32 bytes in base64url without padding, 43 characters";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SettingsConfiguration.class)
          .withPropertyValues(
              "bank.time-zone=Europe/Moscow",
              "bank.card.encryption-key=" + ENCRYPTION_KEY,
              "bank.card.hash-key=" + HASH_KEY)
          .withPropertyValues(BindingErrors.defaults())
          .withPropertyValues(BindingErrors.admin());

  @Test
  void aMissingSigningKeyIsNamedOnce() {
    runner.run(context ->
        assertThat(BindingErrors.of(context))
            .containsExactly("token.signingKey: must not be null"));
  }

  @Test
  void aMalformedSigningKeyIsNamedWithTheExpectedForm() {
    String malformed = SIGNING_KEY + "=";

    runner
        .withPropertyValues("bank.token.signing-key=" + malformed)
        .run(context -> {
          assertThat(BindingErrors.of(context))
              .containsExactly("token.signingKey: must be " + FORM);
          assertThat(context.getStartupFailure()).hasMessageNotContaining(malformed);
        });
  }

  @ParameterizedTest
  @CsvSource({"1, card encryption key", "2, card hash key"})
  void aSigningKeyEqualToACardKeyStopsTheStart(int seed, String other) {
    runner
        .withPropertyValues("bank.token.signing-key=" + key(seed))
        .run(context -> {
          assertThat(BindingErrors.of(context))
              .containsExactly("token.signingKey: must differ from the " + other);
          assertThat(context.getStartupFailure()).hasMessageNotContaining(key(seed));
        });
  }

  @Test
  void twoWrongKeysAreBothNamed() {
    runner
        .withPropertyValues("bank.card.hash-key=short")
        .run(context ->
            assertThat(BindingErrors.of(context))
                .containsExactlyInAnyOrder(
                    "card.hashKey: must be " + FORM, "token.signingKey: must not be null"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0s", "PT30M1S"})
  void aLifetimeOutsideOneSecondToThirtyMinutesStopsTheStart(String ttl) {
    runner
        .withPropertyValues("bank.token.signing-key=" + SIGNING_KEY, "bank.token.ttl=" + ttl)
        .run(context ->
            assertThat(BindingErrors.of(context))
                .singleElement()
                .asString()
                .startsWith("token.ttl:"));
  }

  @Test
  void theLifetimeDefaultsToThirtyMinutes() {
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(SettingsConfiguration.class)
        .withPropertyValues(
            "bank.card.encryption-key=" + ENCRYPTION_KEY,
            "bank.card.hash-key=" + HASH_KEY,
            "bank.token.signing-key=" + SIGNING_KEY)
        .withPropertyValues(BindingErrors.admin())
        .run(context ->
            assertThat(context.getBean(BankProperties.class).token().ttl())
                .isEqualTo(Duration.ofMinutes(30)));
  }
}
