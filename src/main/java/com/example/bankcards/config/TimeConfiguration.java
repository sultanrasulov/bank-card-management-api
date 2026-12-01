package com.example.bankcards.config;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TimeConfiguration {

  // PostgreSQL's timestamptz keeps microseconds, so a finer instant would not survive a round trip.
  private static final Duration TICK = Duration.of(1, ChronoUnit.MICROS);

  @Bean
  Clock clock() {
    return Clock.tick(Clock.systemUTC(), TICK);
  }
}
