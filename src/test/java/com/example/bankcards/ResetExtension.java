package com.example.bankcards;

import com.example.bankcards.security.AttemptThrottle;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Returns the one context to the state a test expects after every integration test, since tests
 * share it and are never rolled back. It first checks that the test moved no money wrongly, then
 * empties every table, whether or not the check passed.
 */
final class ResetExtension implements AfterEachCallback {

  @Override
  public void afterEach(ExtensionContext extension) {
    ApplicationContext context = SpringExtension.getApplicationContext(extension);
    JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
    try {
      MoneyInvariant.check(jdbc);
    } finally {
      truncateEveryTable(jdbc);
      context.getBean(MutableClock.class).reset();
      context.getBean(AttemptThrottle.class).clear();
      context.getBean(StatementRecorder.class).clear();
    }
  }

  // Every table but Liquibase's own, in one statement, so no foreign key orders them.
  private static void truncateEveryTable(JdbcTemplate jdbc) {
    List<@Nullable String> tables =
        jdbc.queryForList(
            "select quote_ident(tablename) from pg_tables where schemaname = current_schema()"
                + " and tablename not like 'databasechangelog%'",
            String.class);
    if (!tables.isEmpty()) {
      jdbc.execute("truncate table " + String.join(", ", tables));
    }
  }
}
