package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.sql.Connection;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The settings every session of the application's pool carries. */
@IntegrationTest
class DatabaseSessionIT {

  @Autowired private DataSource dataSource;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void aSessionWaitsForALockOnlyAsLongAsTheLockTimeout() {
    assertThat(jdbc.queryForObject("show lock_timeout", String.class)).isEqualTo("1s");
  }

  @Test
  void aSessionIdleInATransactionIsEnded() {
    assertThat(jdbc.queryForObject("show idle_in_transaction_session_timeout", String.class))
        .isEqualTo("30s");
  }

  @Test
  void anErrorKeepsItsConstraintButNotTheRowValues() throws Exception {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement()) {
      // Rolled back below, so the temporary table does not stay in a pooled session.
      connection.setAutoCommit(false);
      statement.execute(
          "create temporary table secrets (value text constraint uq_secrets_value unique)");
      statement.execute("insert into secrets values ('row-value-4242')");

      assertThatExceptionOfType(PSQLException.class)
          .isThrownBy(() -> statement.execute("insert into secrets values ('row-value-4242')"))
          .satisfies(error -> {
            assertThat(error.getMessage()).doesNotContain("row-value-4242");
            assertThat(error.getServerErrorMessage())
                .extracting(ServerErrorMessage::getConstraint)
                .isEqualTo("uq_secrets_value");
          });
      connection.rollback();
    }
  }
}
