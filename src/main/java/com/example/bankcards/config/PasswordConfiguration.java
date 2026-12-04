package com.example.bankcards.config;

import com.example.bankcards.security.PasswordEncoders;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The encoder that hashes and checks every password, at the configured cost. */
@Configuration(proxyBeanMethods = false)
class PasswordConfiguration {

  @Bean
  PasswordEncoder passwordEncoder(BankProperties properties) {
    return PasswordEncoders.bcrypt(properties.password().bcryptCost());
  }
}
