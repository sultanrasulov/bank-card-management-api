package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
@Tag("R17")
class DatabaseIT {

  @Autowired private HealthEndpoint health;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void theDatabaseIsHealthy() {
    assertThat(health.healthForPath("db"))
        .extracting(HealthDescriptor::getStatus)
        .isEqualTo(Status.UP);
  }

  @Test
  void theDatabaseIsPostgreSql() {
    assertThat(jdbc.queryForObject("select version()", String.class)).startsWith("PostgreSQL ");
  }
}
