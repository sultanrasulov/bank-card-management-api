package com.example.bankcards;

import org.hibernate.cfg.AvailableSettings;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The beans the one integration-test context adds: its database, its clock, the race gate, the
 * recorder of Hibernate's statements and two failing filters.
 */
@TestConfiguration(proxyBeanMethods = false)
class IntegrationTestConfiguration {

  // The image of the composed stack, so an update of its digest is tested on that very image.
  // Deadlocks are detected after 100 ms, well under the tests' one-second lock timeout, so a
  // deadlock test meets PostgreSQL's detection and never a lock timeout; fsync stays off, as
  // Testcontainers sets it by default. The digest names the image; the tag beside it is a label for
  // readers, which Testcontainers would read as part of the repository's name.
  @Bean
  @ServiceConnection
  PostgreSQLContainer postgres() {
    String image = ComposeFile.image("postgres").replaceFirst(":[^@/]+@", "@");
    PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse(image));
    postgres.withCommand("postgres", "-c", "fsync=off", "-c", "deadlock_timeout=100ms");
    return postgres;
  }

  @Bean
  @Primary
  MutableClock testClock() {
    return new MutableClock();
  }

  // Static, as every BeanPostProcessor, so it is ready before the repository it wraps.
  @Bean
  static RaceGate raceGate() {
    return new RaceGate();
  }

  @Bean
  StatementRecorder statementRecorder() {
    return new StatementRecorder();
  }

  @Bean
  HibernatePropertiesCustomizer statementRecording(StatementRecorder recorder) {
    return properties -> properties.put(AvailableSettings.STATEMENT_INSPECTOR, recorder);
  }

  // On its own paths only, right after the request-id filter and ahead of Spring Security's chain,
  // as the service's boundary filters run, so its fault is never answered by authentication first.
  @Bean
  FilterRegistrationBean<FailingFilter> failingFilter() {
    FilterRegistrationBean<FailingFilter> registration =
        new FilterRegistrationBean<>(new FailingFilter());
    registration.addUrlPatterns(FailingFilter.PATTERN);
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
    return registration;
  }

  // On one path under the cardholder's paths, after Spring Security's chain, as a fault of the code
  // a token reaches: the container's error page then runs after authentication.
  @Bean
  FilterRegistrationBean<FailingFilter> failingFilterAfterAuthentication() {
    FilterRegistrationBean<FailingFilter> registration =
        new FilterRegistrationBean<>(new FailingFilter());
    registration.addUrlPatterns(FailingFilter.THROWS_AFTER_AUTHENTICATION);
    registration.setOrder(SecurityFilterProperties.DEFAULT_FILTER_ORDER + 1);
    return registration;
  }
}
