package com.example.bankcards;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MapPropertySource;

/**
 * The service's keys for the integration tests: drawn once per run, so the one context is cached
 * and no committed value is ever used. Tests run without a profile, so the guard that refuses the
 * development values holds here as in a deployment.
 */
final class TestKeys implements ApplicationContextInitializer<ConfigurableApplicationContext> {

  private static final Map<String, Object> KEYS =
      Map.of(
          "bank.card.encryption-key", draw(),
          "bank.card.hash-key", draw(),
          "bank.token.signing-key", draw());

  @Override
  public void initialize(ConfigurableApplicationContext context) {
    context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("testKeys", KEYS));
  }

  private static String draw() {
    byte[] key = new byte[32];
    new SecureRandom().nextBytes(key);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(key);
  }
}
