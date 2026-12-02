package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;
import javax.sql.DataSource;
import liquibase.Scope;
import liquibase.analytics.configuration.AnalyticsArgs;
import liquibase.command.CommandScope;
import liquibase.command.core.UpdateTestingRollbackCommandStep;
import liquibase.command.core.helpers.DbUrlConnectionArgumentsCommandStep;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@IntegrationTest
@Tag("R18")
class MigrationRollbackIT {

  private static final String EMPTY_DATABASE = "rollback_check";

  @Autowired private PostgreSQLContainer postgres;
  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private Environment environment;

  @Test
  void theChangelogLivesInTheMigrationDirectory() {
    assertThat(changelog()).startsWith("db/migration/");
  }

  @Test
  void liquibaseMigratesTheDatabaseAtStartup() {
    assertThat(
            jdbc.queryForObject(
                "select count(*) from information_schema.tables"
                    + " where table_name = 'databasechangelog'",
                Integer.class))
        .isEqualTo(1);
  }

  @Test
  void everyChangesetRollsBackAndAppliesAgainOnAnEmptyDatabase() throws Exception {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("create database " + EMPTY_DATABASE);
    }
    String url =
        "jdbc:postgresql://%s:%d/%s"
            .formatted(
                postgres.getHost(),
                postgres.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT),
                EMPTY_DATABASE);

    try (Connection connection =
        DriverManager.getConnection(url, postgres.getUsername(), postgres.getPassword())) {
      Database database =
          DatabaseFactory.getInstance()
              .findCorrectDatabaseImplementation(new JdbcConnection(connection));
      Scope.child(
          Map.of(
              Scope.Attr.resourceAccessor.name(),
              new ClassLoaderResourceAccessor(),
              AnalyticsArgs.ENABLED.getKey(),
              false),
          () ->
              new CommandScope(UpdateTestingRollbackCommandStep.COMMAND_NAME)
                  .addArgumentValue(DbUrlConnectionArgumentsCommandStep.DATABASE_ARG, database)
                  .addArgumentValue("changelogFile", changelog())
                  .execute());
    }
  }

  private String changelog() {
    return environment
        .getRequiredProperty("spring.liquibase.change-log")
        .replaceFirst("^classpath:", "");
  }
}
