package com.example.bankcards;

import java.io.Serial;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.hibernate.resource.jdbc.spi.StatementInspector;

/**
 * Records every statement Hibernate sends, so a test can assert what reached the database. One
 * instance serves the one context; requests run on other threads, so the record is thread-safe.
 */
public final class StatementRecorder implements StatementInspector {

  @Serial private static final long serialVersionUID = 1L;

  private final ConcurrentLinkedQueue<String> statements = new ConcurrentLinkedQueue<>();

  @Override
  public String inspect(String sql) {
    statements.add(sql);
    return sql;
  }

  /** The statements sent since the last clear, in lower case, in order. */
  public List<String> statements() {
    return statements.stream().map(sql -> sql.toLowerCase(Locale.ROOT)).toList();
  }

  public void clear() {
    statements.clear();
  }
}
