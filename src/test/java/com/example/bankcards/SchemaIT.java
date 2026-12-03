package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
@Tag("R18")
class SchemaIT {

  private static final Pattern NAME = Pattern.compile("`((?:pk|fk|uq|ck|ix)_[a-z0-9_]+)`");

  // The tables of later phases, whose names the design already lists; the list shrinks as each
  // phase creates its tables.
  private static final Pattern LATER_TABLES =
      Pattern.compile("^(?:pk|fk|uq|ck|ix)_(?:transfers|card_block_requests)(?:_.*)?$");

  private static final String USER_ID = "0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2e";
  private static final String CARD_ID = "0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2f";
  private static final String IDEMPOTENCY_KEY = "0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d30";
  private static final String LATER = "2026-12-03T10:00:00Z";
  private static final String EARLIER = "2026-12-03T09:00:00Z";

  @Autowired private JdbcTemplate jdbc;

  // A valid row in each table, for the unique keys to meet.
  @BeforeEach
  void aValidUserCardAndHash() {
    insertUser(USER_ID, "alice", "USER", "ACTIVE", LATER, LATER);
    insertCard(CARD_ID, bytes(45), "7899", "2030-02-01", "ACTIVE", "100.00", "100.00", null);
    jdbc.update(
        "insert into card_number_hashes (card_id, number_hash) values (?::uuid, ?)",
        CARD_ID,
        bytes(32));
  }

  @Test
  void everyNameTheDesignGivesTheseTablesExists() {
    assertThat(schemaNames()).containsAll(designNames());
  }

  @Test
  void everyNameInTheSchemaIsOneTheDesignGives() {
    assertThat(designNames()).containsAll(schemaNames());
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("brokenRows")
  void aRowThatBreaksAConstraintIsRefusedByItsName(String constraint, String statement) {
    assertThat(refusingConstraint(statement)).isEqualTo(constraint);
  }

  static Stream<Arguments> brokenRows() {
    String user =
        "insert into users (id, username, password_hash, role, status, registered_at,"
            + " password_changed_at, version) values (gen_random_uuid(), %s, 'hash', %s, %s,"
            + " '"
            + LATER
            + "', %s, 0)";
    String card =
        "insert into cards (id, cardholder_id, idempotency_key, number_ciphertext, last_four,"
            + " expiry_date, state, initial_balance, balance, issued_at, closed_at, version)"
            + " values (gen_random_uuid(), '"
            + USER_ID
            + "', gen_random_uuid(), %s, %s, %s, %s,"
            + " %s, %s, '"
            + LATER
            + "', %s, 0)";
    String valid45 = "decode(repeat('00', 45), 'hex')";
    return Stream.of(
        Arguments.of(
            "ck_users_username",
            user.formatted("'Alice'", "'USER'", "'ACTIVE'", "'" + LATER + "'")),
        Arguments.of(
            "ck_users_role", user.formatted("'bob'", "'ROOT'", "'ACTIVE'", "'" + LATER + "'")),
        Arguments.of(
            "ck_users_status", user.formatted("'bob'", "'USER'", "'GONE'", "'" + LATER + "'")),
        Arguments.of(
            "ck_users_password_changed_at",
            user.formatted("'bob'", "'USER'", "'ACTIVE'", "'" + EARLIER + "'")),
        Arguments.of(
            "ck_cards_number_ciphertext_length",
            card.formatted(
                "decode(repeat('00', 44), 'hex')",
                "'7899'",
                "'2030-02-01'",
                "'ACTIVE'",
                "100",
                "100",
                "null")),
        Arguments.of(
            "ck_cards_last_four",
            card.formatted(valid45, "'78a9'", "'2030-02-01'", "'ACTIVE'", "100", "100", "null")),
        Arguments.of(
            "ck_cards_expiry_date",
            card.formatted(valid45, "'7899'", "'2030-02-02'", "'ACTIVE'", "100", "100", "null")),
        Arguments.of(
            "ck_cards_state",
            card.formatted(valid45, "'7899'", "'2030-02-01'", "'LOST'", "100", "100", "null")),
        Arguments.of(
            "ck_cards_initial_balance",
            card.formatted(valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "-0.01", "0", "null")),
        Arguments.of(
            "ck_cards_balance",
            card.formatted(valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "0", "-0.01", "null")),
        Arguments.of(
            "ck_cards_closed_at",
            card.formatted(
                valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "0", "0", "'" + EARLIER + "'")),
        Arguments.of(
            "ck_cards_closed_empty",
            card.formatted(
                valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "100", "100", "'" + LATER + "'")),
        Arguments.of(
            "ck_card_number_hashes_length", hashOfASecondCard("decode(repeat('00', 31), 'hex')")),
        Arguments.of(
            "uq_users_username",
            user.formatted("'alice'", "'USER'", "'ACTIVE'", "'" + LATER + "'")),
        Arguments.of(
            "uq_cards_idempotency_key",
            card.replace(
                    "gen_random_uuid(), %s, %s, %s, %s,",
                    "'" + IDEMPOTENCY_KEY + "', %s, %s, %s, %s,")
                .formatted(valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "100", "100", "null")),
        Arguments.of(
            "uq_card_number_hashes_number_hash",
            hashOfASecondCard("decode(repeat('00', 32), 'hex')")),
        Arguments.of(
            "fk_cards_cardholder_id",
            card.replace("'" + USER_ID + "'", "gen_random_uuid()")
                .formatted(valid45, "'7899'", "'2030-02-01'", "'ACTIVE'", "100", "100", "null")),
        Arguments.of(
            "fk_card_number_hashes_card_id",
            "insert into card_number_hashes (card_id, number_hash)"
                + " values (gen_random_uuid(), decode(repeat('01', 32), 'hex'))"));
  }

  // One statement: a second, valid card, and a hash row for it, so only the hash can be refused.
  private static String hashOfASecondCard(String hash) {
    return "with second as (insert into cards (id, cardholder_id, idempotency_key,"
        + " number_ciphertext, last_four, expiry_date, state, initial_balance, balance, issued_at,"
        + " version) values (gen_random_uuid(), '"
        + USER_ID
        + "', gen_random_uuid(), decode(repeat('00', 45), 'hex'), '7899', '2030-02-01', 'ACTIVE',"
        + " 0, 0, '"
        + LATER
        + "', 0) returning id) insert into card_number_hashes (card_id, number_hash) select id, "
        + hash
        + " from second";
  }

  @Test
  void aValidRowOfEachTableIsAccepted() {
    for (String table : List.of("users", "cards", "card_number_hashes")) {
      assertThat(jdbc.queryForObject("select count(*) from " + table, Integer.class))
          .as(table)
          .isOne();
    }
  }

  @Test
  void theMoneyInvariantHoldsWhenBalancesAddUpToTheInitialBalances() {
    MoneyInvariant.check(jdbc);
  }

  @Test
  void theMoneyInvariantHoldsOnAnEmptyDatabase() {
    jdbc.execute("truncate table card_number_hashes, cards, users");

    MoneyInvariant.check(jdbc);
  }

  @Test
  void theMoneyInvariantFailsWhenBalancesDoNotAddUp() {
    jdbc.update("update cards set balance = 99.99 where id = ?::uuid", CARD_ID);

    Throwable failure = catchThrowable(() -> MoneyInvariant.check(jdbc));
    // Put right before the extension checks the invariant after this test.
    jdbc.update("update cards set balance = initial_balance where id = ?::uuid", CARD_ID);

    assertThat(failure).isInstanceOf(AssertionError.class).hasMessageContaining("99.99");
  }

  private Set<String> designNames() {
    List<String> lines = DesignDocument.read().lines().toList();
    Set<String> names = new TreeSet<>();
    for (String line : DesignDocument.section(lines, "### 6.2 ")) {
      Matcher name = NAME.matcher(line);
      while (name.find()) {
        names.add(name.group(1));
      }
    }
    names.removeIf(name -> LATER_TABLES.matcher(name).matches());
    return names;
  }

  // Every constraint and index but Liquibase's own and the NOT NULL entries, which PostgreSQL
  // records in pg_constraint under names it generates.
  private Set<String> schemaNames() {
    Set<String> names = new TreeSet<>();
    names.addAll(
        jdbc.queryForList(
            "select c.conname from pg_constraint c join pg_class t on t.oid = c.conrelid"
                + " where t.relnamespace = current_schema()::regnamespace and c.contype <> 'n'"
                + " and t.relname not like 'databasechangelog%'",
            String.class));
    names.addAll(
        jdbc.queryForList(
            "select indexname from pg_indexes where schemaname = current_schema()"
                + " and tablename not like 'databasechangelog%'",
            String.class));
    return names;
  }

  private String refusingConstraint(String statement) {
    DataIntegrityViolationException refusal =
        assertThatExceptionOfType(DataIntegrityViolationException.class)
            .isThrownBy(() -> jdbc.execute(statement))
            .actual();
    assertThat(refusal.getMostSpecificCause()).isInstanceOf(PSQLException.class);
    ServerErrorMessage message =
        Objects.requireNonNull(
            ((PSQLException) refusal.getMostSpecificCause()).getServerErrorMessage());
    return String.valueOf(message.getConstraint());
  }

  private void insertUser(
      String id, String username, String role, String status, String registered, String changed) {
    jdbc.update(
        "insert into users (id, username, password_hash, role, status, registered_at,"
            + " password_changed_at, version) values (?::uuid, ?, 'hash', ?, ?, ?::timestamptz,"
            + " ?::timestamptz, 0)",
        id,
        username,
        role,
        status,
        registered,
        changed);
  }

  private void insertCard(
      String id,
      byte[] ciphertext,
      String lastFour,
      String expiry,
      String state,
      String initial,
      String balance,
      @Nullable String closedAt) {
    jdbc.update(
        "insert into cards (id, cardholder_id, idempotency_key, number_ciphertext, last_four,"
            + " expiry_date, state, initial_balance, balance, issued_at, closed_at, version)"
            + " values (?::uuid, ?::uuid, ?::uuid, ?, ?, ?::date, ?, ?::numeric,"
            + " ?::numeric, ?::timestamptz, ?::timestamptz, 0)",
        id,
        USER_ID,
        IDEMPOTENCY_KEY,
        ciphertext,
        lastFour,
        expiry,
        state,
        initial,
        balance,
        LATER,
        closedAt);
  }

  private static byte[] bytes(int length) {
    return new byte[length];
  }
}
