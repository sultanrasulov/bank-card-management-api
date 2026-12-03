package com.example.bankcards.repository;

import static com.example.bankcards.Builders.NOW;
import static com.example.bankcards.Builders.TODAY;
import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.StatementRecorder;
import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.CardState;
import com.example.bankcards.entity.ClosedAt;
import com.example.bankcards.entity.IssuedAt;
import com.example.bankcards.entity.PasswordChangedAt;
import com.example.bankcards.entity.RegisteredAt;
import com.example.bankcards.entity.User;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The first mapping test: typed identifiers in both roles, the converters, the derived queries, the
 * specifications, the paging and the locking all work together on Hibernate and PostgreSQL.
 */
@IntegrationTest
class MappingIT {

  @Autowired private UserRepository users;
  @Autowired private CardRepository cards;
  @Autowired private TransactionTemplate transaction;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private StatementRecorder recorder;

  @Test
  void oneIdentifierTypeIsTheUsersIdAndTheCardsReference() {
    User cardholder = users.save(aUser().build());
    Card card = cards.save(aCard(cardholder).build());

    assertThat(users.findById(cardholder.id())).isPresent();
    assertThat(cards.findById(card.id()))
        .get()
        .extracting(Card::cardholderId)
        .isEqualTo(cardholder.id());
    assertThat(cards.findByCardholderId(cardholder.id()))
        .extracting(Card::id)
        .containsExactly(card.id());
  }

  @Test
  void eventTimesRoundTripToTheMicrosecond() {
    User cardholder = users.save(aUser().build());
    Card card = cards.save(aCard(cardholder).build());

    User user = users.findById(cardholder.id()).orElseThrow();
    assertThat(user.registeredAt()).isEqualTo(new RegisteredAt(NOW));
    assertThat(user.passwordChangedAt()).isEqualTo(new PasswordChangedAt(NOW));
    assertThat(cards.findById(card.id()).orElseThrow().issuedAt()).isEqualTo(new IssuedAt(NOW));
  }

  @Test
  void everyValueComesBackAsItWasSaved() {
    User cardholder = users.save(aUser().build());
    Card card = cards.save(aCard(cardholder).initialBalance("250.50").build());

    User user = users.findById(cardholder.id()).orElseThrow();
    Card loaded = cards.findById(card.id()).orElseThrow();
    assertThat(user).usingRecursiveComparison().ignoringFields("version").isEqualTo(cardholder);
    assertThat(loaded).usingRecursiveComparison().ignoringFields("version").isEqualTo(card);
  }

  @Test
  void specificationsFilterByCardholderAndState() {
    User cardholder = users.save(aUser().build());
    Card active = cards.save(aCard(cardholder).build());
    Card blocked = cards.save(aCard(cardholder).build());
    cards.save(aCard(users.save(aUser().build())).build());
    jdbc.update("update cards set state = 'BLOCKED' where id = ?", blocked.id().value());

    assertThat(
            cards.findAll(
                CardSpecifications.heldBy(cardholder.id())
                    .and(CardSpecifications.inState(CardState.ACTIVE))))
        .extracting(Card::id)
        .containsExactly(active.id());
    assertThat(
            cards.findAll(
                CardSpecifications.heldBy(cardholder.id())
                    .and(CardSpecifications.inState(CardState.BLOCKED))))
        .extracting(Card::id)
        .containsExactly(blocked.id());
  }

  @Test
  void cardsArePagedInTheOrderOfTheirIdentifiers() {
    User cardholder = users.save(aUser().build());
    for (int i = 0; i < 3; i++) {
      cards.save(aCard(cardholder).build());
    }
    // PostgreSQL orders uuid by its bytes, unsigned; Java's UUID.compareTo would not agree.
    List<CardId> ordered =
        jdbc.query(
            "select id from cards order by id",
            (row, index) -> new CardId(row.getObject(1, UUID.class)));

    Page<Card> first = cards.findAll(PageRequest.of(0, 2, Sort.by("id")));

    assertThat(first.getContent())
        .extracting(Card::id)
        .containsExactlyElementsOf(ordered.subList(0, 2));
    assertThat(first.getTotalElements()).isEqualTo(3);
  }

  @Test
  void savingANewUserSendsNoSelectBeforeItsInsert() {
    User user = aUser().build();
    recorder.clear();

    users.save(user);

    assertThat(recorder.statements())
        .singleElement()
        .satisfies(sql -> assertThat(sql).startsWith("insert into users"));
  }

  @Test
  void loadingAndCommittingWithoutAChangeSendsNoUpdate() {
    User cardholder = users.save(aUser().build());
    Card card = cards.save(aCard(cardholder).build());
    recorder.clear();

    transaction.executeWithoutResult(status -> {
      assertThat(users.findById(cardholder.id())).isPresent();
      // Reading the number decrypts it; a fresh encryption would differ from the stored one.
      assertThat(cards.findById(card.id()).orElseThrow().number()).isEqualTo(card.number());
    });

    assertThat(recorder.statements()).noneMatch(sql -> sql.startsWith("update"));
    assertThat(versionOf("cards", card.id().value())).isZero();
    assertThat(versionOf("users", cardholder.id().value())).isZero();
  }

  @Test
  void anOwnerReadForAnotherAggregateGainsExactlyOneVersion() {
    User cardholder = users.save(aUser().build());

    transaction.executeWithoutResult(
        status -> assertThat(users.findAsOwnerById(cardholder.id())).isPresent());

    assertThat(versionOf("users", cardholder.id().value())).isOne();
  }

  @Test
  @Tag("R3")
  @Tag("R16")
  void theCardsRowHoldsTheNumberOnlyEncrypted() {
    Card card = cards.save(aCard(users.save(aUser().build())).build());

    String row =
        jdbc.queryForObject(
            "select row_to_json(c)::text from cards c where id = ?",
            String.class,
            card.id().value());
    assertThat(row).doesNotContainPattern("[0-9]{16}").doesNotContain(card.number().digits());
    assertThat(
            jdbc.queryForObject(
                "select octet_length(number_ciphertext) from cards where id = ?",
                Integer.class,
                card.id().value()))
        .isEqualTo(45);
    assertThat(cards.findById(card.id()).orElseThrow().number()).isEqualTo(card.number());
  }

  @Test
  @Tag("R22")
  void aChangedUserIsUpdatedWithoutItsWriteOnceColumns() {
    User saved = users.save(aUser().build());
    recorder.clear();

    transaction.executeWithoutResult(
        status -> users.findById(saved.id()).orElseThrow(AssertionError::new).suspend());

    assertThat(recorder.statements())
        .filteredOn(sql -> sql.startsWith("update"))
        .singleElement()
        .extracting(MappingIT::assignedColumns)
        .isEqualTo(List.of("password_changed_at", "password_hash", "role", "status", "version"));
  }

  @Test
  @Tag("R6")
  void aChangedCardIsUpdatedWithoutItsWriteOnceColumns() {
    Card saved = cards.save(aCard(users.save(aUser().build())).build());
    recorder.clear();

    transaction.executeWithoutResult(
        status -> cards.findById(saved.id()).orElseThrow(AssertionError::new).block(TODAY));

    assertThat(recorder.statements())
        .filteredOn(sql -> sql.startsWith("update"))
        .singleElement()
        .extracting(MappingIT::assignedColumns)
        .isEqualTo(List.of("balance", "closed_at", "state", "version"));
  }

  @Test
  void aClosedCardKeepsItsMomentOfClosing() {
    Card saved = cards.save(aCard(users.save(aUser().build())).initialBalance("0").build());
    Instant later = NOW.plusSeconds(60);

    transaction.executeWithoutResult(
        status -> cards.findById(saved.id()).orElseThrow(AssertionError::new).close(later));

    assertThat(cards.findById(saved.id()).orElseThrow(AssertionError::new).closedAt())
        .contains(new ClosedAt(later));
  }

  // The columns an UPDATE assigns, sorted, since their order is Hibernate's own.
  private static List<String> assignedColumns(String update) {
    String assignments = update.substring(update.indexOf(" set ") + 5, update.indexOf(" where "));
    return Arrays.stream(assignments.split(","))
        .map(assignment -> assignment.substring(0, assignment.indexOf('=')).strip())
        .sorted()
        .toList();
  }

  private long versionOf(String table, UUID id) {
    Long version =
        jdbc.queryForObject("select version from " + table + " where id = ?", Long.class, id);
    return version == null ? -1 : version;
  }
}
