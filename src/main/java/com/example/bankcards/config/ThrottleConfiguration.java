package com.example.bankcards.config;

import com.example.bankcards.security.AttemptThrottle;
import com.example.bankcards.security.ThrottleSettings;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The throttle of attempts, with the validated limits. */
@Configuration(proxyBeanMethods = false)
class ThrottleConfiguration {

  @Bean
  ThrottleSettings throttleSettings(BankProperties properties) {
    BankProperties.Throttle throttle = properties.throttle();
    return new ThrottleSettings(
        throttle.pairLimit(), throttle.addressLimit(), throttle.window(), throttle.maxEntries());
  }

  @Bean
  AttemptThrottle attemptThrottle(ThrottleSettings settings, Clock clock) {
    return new AttemptThrottle(settings, clock);
  }
}
