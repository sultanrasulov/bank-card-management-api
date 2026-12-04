package com.example.bankcards;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ContextConfiguration;

/**
 * Every integration test carries this one annotation, so Spring caches a single context: the
 * application, its connection pool and its database start once per run. A test that added its own
 * properties or mocks would start a second context. The service listens on a random port and the
 * tests call it through a real HTTP client, so a request the container or a filter refuses behaves
 * as it does for a client.
 *
 * <p>The service's keys are drawn for the run by {@link TestKeys}. The lock timeout is one second,
 * so a lock test finishes quickly; it is set where production sets it, because the session that
 * waits for a lock is the application's. BCrypt runs at its lowest cost, so a login takes
 * milliseconds.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "spring.datasource.hikari.data-source-properties.options="
          + "-c lock_timeout=1s -c idle_in_transaction_session_timeout=30s",
      "bank.password.bcrypt-cost=4"
    })
@ContextConfiguration(initializers = TestKeys.class)
@Import(IntegrationTestConfiguration.class)
@ExtendWith(ResetExtension.class)
public @interface IntegrationTest {}
