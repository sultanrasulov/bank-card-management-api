package com.example.bankcards.config;

import com.example.bankcards.service.UserService;
import com.example.bankcards.util.UuidV7Generator;
import java.security.SecureRandom;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The identifiers the services create, and the first admin. */
@Configuration(proxyBeanMethods = false)
class UserConfiguration {

  @Bean
  UuidV7Generator uuidV7Generator() {
    return new UuidV7Generator(new SecureRandom());
  }

  @Bean
  FirstAdmin firstAdmin(UserService users, BankProperties properties) {
    return new FirstAdmin(users, properties.admin());
  }
}
