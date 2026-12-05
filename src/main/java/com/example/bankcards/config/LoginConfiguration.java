package com.example.bankcards.config;

import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.AttemptThrottle;
import com.example.bankcards.security.Login;
import com.example.bankcards.security.TokenIssuer;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * The login, which builds its own provider. A provider or a user-details bean would instead
 * configure Spring Security's global authentication manager, behind every filter chain.
 */
@Configuration(proxyBeanMethods = false)
class LoginConfiguration {

  @Bean
  Login login(
      UserRepository users,
      PasswordEncoder encoder,
      AttemptThrottle throttle,
      TokenIssuer issuer,
      Clock clock) {
    return new Login(users::findByUsername, encoder, throttle, issuer, clock);
  }
}
