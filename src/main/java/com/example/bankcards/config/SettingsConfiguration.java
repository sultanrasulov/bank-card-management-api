package com.example.bankcards.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BankProperties.class)
class SettingsConfiguration {

  // Static, so the guard runs before this class or any other bean is created.
  @Bean
  static DevelopmentSecretGuard developmentSecretGuard(ConfigurableEnvironment environment) {
    return new DevelopmentSecretGuard(environment);
  }
}
