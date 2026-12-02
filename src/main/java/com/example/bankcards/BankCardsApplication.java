package com.example.bankcards;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Without it, Spring Boot creates an in-memory user and logs its generated password.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class BankCardsApplication {

  public static void main(String[] args) {
    SpringApplication.run(BankCardsApplication.class, args);
  }
}
