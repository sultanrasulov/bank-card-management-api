package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class SecretTest {

  @Test
  void toStringShowsNoPartOfTheValue() {
    Secret secret = new Secret("dev-only-token-signing-key");

    assertThat(secret.toString())
        .doesNotContain("dev")
        .doesNotContain("only")
        .doesNotContain("token")
        .doesNotContain("key");
  }

  @Test
  void aSettingBindsAsASecret() {
    Binder binder = new Binder(new MapConfigurationPropertySource(Map.of("bank.key", "s3cret")));

    assertThat(binder.bind("bank.key", Secret.class).get().value()).isEqualTo("s3cret");
  }

  @Test
  void valueIsKeptForTheCodeThatBuildsAKey() {
    assertThat(new Secret("s3cret").value()).isEqualTo("s3cret");
  }
}
