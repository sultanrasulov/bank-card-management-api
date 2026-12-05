package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** The first admin's credentials, checked by the rules of every username and password. */
@Tag("R7")
class AdminSettingsTest {

  private static final String SHORT_PASSWORD = "fourteen-chars";

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withUserConfiguration(SettingsConfiguration.class)
          .withPropertyValues("bank.time-zone=Europe/Moscow")
          .withPropertyValues(BindingErrors.validKeys());

  @Test
  void theCredentialsAreBound() {
    runner.run(context -> {
      BankProperties.Admin admin = context.getBean(BankProperties.class).admin();

      assertThat(admin.username()).isEqualTo(BindingErrors.ADMIN_USERNAME);
      assertThat(admin.password().value()).isEqualTo(BindingErrors.ADMIN_PASSWORD);
      assertThat(admin.toString()).doesNotContain(BindingErrors.ADMIN_PASSWORD);
    });
  }

  // The short names of the first admin's variables are bound by application.yml, not by relaxed
  // binding, which would read BANK_ADMIN_USERNAME.
  @Test
  void theVariablesOfTheFirstAdminAreReadUnderTheirShortNames() {
    configured()
        .withPropertyValues(
            "ADMIN_USERNAME=" + BindingErrors.ADMIN_USERNAME,
            "ADMIN_PASSWORD=" + BindingErrors.ADMIN_PASSWORD)
        .run(context -> {
          BankProperties.Admin admin = context.getBean(BankProperties.class).admin();

          assertThat(admin.username()).isEqualTo(BindingErrors.ADMIN_USERNAME);
          assertThat(admin.password().value()).isEqualTo(BindingErrors.ADMIN_PASSWORD);
        });
  }

  @Test
  void withoutTheVariablesTheStartStops() {
    configured().run(context -> assertThat(context).hasFailed());
  }

  @Test
  void missingCredentialsAreBothNamed() {
    new ApplicationContextRunner()
        .withUserConfiguration(SettingsConfiguration.class)
        .withPropertyValues("bank.time-zone=Europe/Moscow")
        .withPropertyValues(BindingErrors.keysAndDefaults())
        .run(context ->
            assertThat(BindingErrors.of(context))
                .containsExactlyInAnyOrder(
                    "admin.username: must not be null", "admin.password: must not be null"));
  }

  private static ApplicationContextRunner configured() {
    return new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(SettingsConfiguration.class)
        .withPropertyValues(
            "bank.card.encryption-key=" + BindingErrors.key(1),
            "bank.card.hash-key=" + BindingErrors.key(2),
            "bank.token.signing-key=" + BindingErrors.key(3));
  }

  @Test
  void aUsernameOutOfRuleIsNamed() {
    runner
        .withPropertyValues("bank.admin.username=a")
        .run(context ->
            assertThat(BindingErrors.of(context))
                .containsExactly("admin.username: must be a valid username"));
  }

  // A password that breaks the rule would be hashed at the first start and fail there instead.
  @Test
  void aPasswordOutOfRuleIsNamedButNotShown() {
    assertThat(SHORT_PASSWORD).hasSize(14);

    runner
        .withPropertyValues("bank.admin.password=" + SHORT_PASSWORD)
        .run(context -> {
          assertThat(BindingErrors.of(context))
              .containsExactly(
                  "admin.password: must have at least 15 characters and at most 72 bytes in"
                      + " UTF-8");
          assertThat(BindingErrors.rejectedValues(context))
              .isNotEmpty()
              .allSatisfy(value -> assertThat(value).doesNotContain(SHORT_PASSWORD));
        });
  }
}
