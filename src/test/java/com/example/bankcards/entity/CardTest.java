package com.example.bankcards.entity;

import static com.example.bankcards.Builders.NOW;
import static com.example.bankcards.Builders.TODAY;
import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R1")
@Tag("R2")
@Tag("R22")
class CardTest {

  private static final Instant LATER = NOW.plusSeconds(60);
  private static final ExpiryDate THIS_MONTH = new ExpiryDate(YearMonth.from(TODAY));
  private static final LocalDate LAST_DAY_OF_THE_MONTH = TODAY.withDayOfMonth(31);
  private static final LocalDate NEXT_MONTH = TODAY.plusMonths(1).withDayOfMonth(1);
  private static final String LARGEST = "99999999999999999.99";

  private final User cardholder = aUser().build();

  @Test
  void issuingSetsEveryFieldFromItsArguments() {
    CardId id = new CardId(UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2f"));
    IdempotencyKey key =
        new IdempotencyKey(UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d30"));
    CardNumber number = CardNumber.generate("400000", new SplittableRandom(7));
    ExpiryDate expiry = new ExpiryDate(YearMonth.of(2029, 5));

    Card card = cardholder.issueCard(id, key, number, expiry, Money.parse("250.50"), NOW, TODAY);

    assertThat(card.id()).isEqualTo(id);
    assertThat(card.cardholderId()).isEqualTo(cardholder.id());
    assertThat(card.idempotencyKey()).isEqualTo(key);
    assertThat(card.number()).isEqualTo(number);
    assertThat(card.lastFour()).isEqualTo(number.lastFour());
    assertThat(card.expiryDate()).isEqualTo(expiry);
    assertThat(card.state()).isEqualTo(CardState.ACTIVE);
    assertThat(card.initialBalance()).isEqualTo(Money.parse("250.50"));
    assertThat(card.balance()).isEqualTo(Money.parse("250.50"));
    assertThat(card.issuedAt()).isEqualTo(new IssuedAt(NOW));
    assertThat(card.closedAt()).isEmpty();
    // No version until the first save: Spring Data reads it to tell a new card from a stored one.
    assertThat(card.version()).isNull();
  }

  @Test
  void withoutAnExpiryDateTheDefaultOfTheIssueDayIsTaken() {
    assertThat(aCard(cardholder).build().expiryDate()).isEqualTo(ExpiryDate.defaultFor(TODAY));
  }

  @Test
  void theCurrentMonthIsStillAValidExpiryDate() {
    ExpiryDate thisMonth = new ExpiryDate(YearMonth.from(TODAY));

    assertThat(aCard(cardholder).expiryDate(thisMonth).build().expiryDate()).isEqualTo(thisMonth);
  }

  @Test
  void anExpiryDateInThePastIsInvalid() {
    ExpiryDate lastMonth = new ExpiryDate(YearMonth.from(TODAY).minusMonths(1));

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> aCard(cardholder).expiryDate(lastMonth).build())
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.EXPIRY_DATE_IN_PAST);
  }

  @Test
  void aCardIsHeldOnlyByItsCardholder() {
    Card card = aCard(cardholder).build();

    assertThat(card.isHeldBy(aUser().build().id())).isFalse();
  }

  @Test
  void aZeroInitialBalanceIsAllowed() {
    assertThat(aCard(cardholder).initialBalance("0").build().balance()).isEqualTo(Money.ZERO);
  }

  @Test
  void aCardIsActiveThroughTheLastDayOfItsExpiryMonth() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();

    assertThat(card.status(TODAY)).isEqualTo(CardStatus.ACTIVE);
    assertThat(card.status(LAST_DAY_OF_THE_MONTH)).isEqualTo(CardStatus.ACTIVE);
  }

  @Test
  void aCardIsExpiredFromTheDayAfterItsExpiryMonth() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();

    assertThat(card.status(NEXT_MONTH)).isEqualTo(CardStatus.EXPIRED);
  }

  @Test
  void expiredWinsOverBlocked() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();
    card.block(TODAY);

    assertThat(card.status(TODAY)).isEqualTo(CardStatus.BLOCKED);
    assertThat(card.status(NEXT_MONTH)).isEqualTo(CardStatus.EXPIRED);
  }

  @Test
  @Tag("R6")
  void blockingAnActiveCardSetsOnlyItsState() {
    Card card = aCard(cardholder).build();
    List<Object> before = stateOf(card);

    card.block(TODAY);

    assertThat(stateOf(card)).isEqualTo(with(before, STATE, CardState.BLOCKED));
  }

  @Test
  @Tag("R6")
  void activatingABlockedCardSetsOnlyItsState() {
    Card card = aCard(cardholder).build();
    card.block(TODAY);
    List<Object> before = stateOf(card);

    card.activate(TODAY);

    assertThat(stateOf(card)).isEqualTo(with(before, STATE, CardState.ACTIVE));
  }

  @Test
  void blockingABlockedCardIsRefused() {
    Card card = aCard(cardholder).build();
    card.block(TODAY);

    assertRefusedUnchanged(card, () -> card.block(TODAY), DomainCode.CARD_NOT_ACTIVE);
  }

  @Test
  void blockingAnExpiredCardIsRefused() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();

    assertRefusedUnchanged(card, () -> card.block(NEXT_MONTH), DomainCode.CARD_NOT_ACTIVE);
  }

  @Test
  void activatingAnActiveCardIsRefused() {
    Card card = aCard(cardholder).build();

    assertRefusedUnchanged(card, () -> card.activate(TODAY), DomainCode.CARD_NOT_BLOCKED);
  }

  @Test
  void activatingAnExpiredCardIsRefused() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();
    card.block(TODAY);

    assertRefusedUnchanged(card, () -> card.activate(NEXT_MONTH), DomainCode.CARD_NOT_BLOCKED);
  }

  @Test
  void aDebitTakesTheAmountFromTheBalance() {
    Card card = aCard(cardholder).initialBalance("100.00").build();

    card.debit(Money.parse("30.50"), TODAY);

    assertThat(card.balance()).isEqualTo(Money.parse("69.50"));
    assertThat(card.initialBalance()).isEqualTo(Money.parse("100.00"));
  }

  @Test
  void aDebitOfTheWholeBalanceLeavesZero() {
    Card card = aCard(cardholder).initialBalance("100.00").build();

    card.debit(Money.parse("100.00"), TODAY);

    assertThat(card.balance()).isEqualTo(Money.ZERO);
  }

  @Test
  void aDebitAboveTheBalanceIsRefused() {
    Card card = aCard(cardholder).initialBalance("100.00").build();

    assertRefusedUnchanged(
        card, () -> card.debit(Money.parse("100.01"), TODAY), DomainCode.INSUFFICIENT_FUNDS);
  }

  @Test
  void aCreditAddsTheAmountToTheBalance() {
    Card card = aCard(cardholder).initialBalance("100.00").build();

    card.credit(Money.parse("0.01"), TODAY);

    assertThat(card.balance()).isEqualTo(Money.parse("100.01"));
  }

  @Test
  void aCreditUpToTheExactMaximumIsAccepted() {
    Card card = aCard(cardholder).initialBalance("99999999999999999.98").build();

    card.credit(Money.parse("0.01"), TODAY);

    assertThat(card.balance()).isEqualTo(Money.parse(LARGEST));
  }

  @Test
  void aCreditOneKopeckAboveTheMaximumIsRefused() {
    Card card = aCard(cardholder).initialBalance(LARGEST).build();

    assertRefusedUnchanged(
        card, () -> card.credit(Money.parse("0.01"), TODAY), DomainCode.BALANCE_LIMIT_EXCEEDED);
  }

  @Test
  void aZeroAmountIsRefusedForADebitAndACredit() {
    Card card = aCard(cardholder).build();

    assertRefusedUnchanged(
        card, () -> card.debit(Money.ZERO, TODAY), DomainCode.NON_POSITIVE_TRANSFER_AMOUNT);
    assertRefusedUnchanged(
        card, () -> card.credit(Money.ZERO, TODAY), DomainCode.NON_POSITIVE_TRANSFER_AMOUNT);
  }

  @Test
  void aBlockedCardIsNeitherDebitedNorCredited() {
    Card card = aCard(cardholder).build();
    card.block(TODAY);

    assertRefusedUnchanged(
        card, () -> card.debit(Money.parse("1"), TODAY), DomainCode.CARD_NOT_ACTIVE);
    assertRefusedUnchanged(
        card, () -> card.credit(Money.parse("1"), TODAY), DomainCode.CARD_NOT_ACTIVE);
  }

  @Test
  void anExpiredCardIsNeitherDebitedNorCredited() {
    Card card = aCard(cardholder).expiryDate(THIS_MONTH).build();

    assertRefusedUnchanged(
        card, () -> card.debit(Money.parse("1"), NEXT_MONTH), DomainCode.CARD_NOT_ACTIVE);
    assertRefusedUnchanged(
        card, () -> card.credit(Money.parse("1"), NEXT_MONTH), DomainCode.CARD_NOT_ACTIVE);
  }

  // The request's own fault comes first, so a blocked card never hides a zero amount.
  @Test
  void anAmountIsCheckedBeforeTheCard() {
    Card card = aCard(cardholder).build();
    card.block(TODAY);

    assertRefusedUnchanged(
        card, () -> card.debit(Money.ZERO, TODAY), DomainCode.NON_POSITIVE_TRANSFER_AMOUNT);
    assertRefusedUnchanged(
        card, () -> card.credit(Money.ZERO, TODAY), DomainCode.NON_POSITIVE_TRANSFER_AMOUNT);
  }

  // A blocked card is reported as blocked, not as short of money or full.
  @Test
  void theCardIsCheckedBeforeItsBalance() {
    Card poor = aCard(cardholder).initialBalance("100.00").build();
    poor.block(TODAY);
    Card full = aCard(cardholder).initialBalance(LARGEST).build();
    full.block(TODAY);

    assertRefusedUnchanged(
        poor, () -> poor.debit(Money.parse("100.01"), TODAY), DomainCode.CARD_NOT_ACTIVE);
    assertRefusedUnchanged(
        full, () -> full.credit(Money.parse("0.01"), TODAY), DomainCode.CARD_NOT_ACTIVE);
  }

  @Test
  void theChecksAloneChangeNothing() {
    Card card = aCard(cardholder).build();
    List<Object> before = stateOf(card);

    card.requireDebitable(Money.parse("100.00"), TODAY);
    card.requireCreditable(Money.parse("100.00"), TODAY);

    assertThat(stateOf(card)).isEqualTo(before);
  }

  @Test
  @Tag("R6")
  void closingSetsClosedAtToExactlyNowAndNothingElse() {
    Card card = aCard(cardholder).initialBalance("0").build();
    List<Object> before = stateOf(card);

    card.close(LATER);

    assertThat(stateOf(card)).isEqualTo(with(before, CLOSED_AT, Optional.of(new ClosedAt(LATER))));
  }

  @Test
  void aCardClosesAtTheMomentOfItsIssue() {
    Card card = aCard(cardholder).initialBalance("0").build();

    card.close(NOW);

    assertThat(card.closedAt()).contains(new ClosedAt(NOW));
  }

  @Test
  void aBlockedOrExpiredCardCloses() {
    Card blocked = aCard(cardholder).initialBalance("0").build();
    blocked.block(TODAY);
    Card expired = aCard(cardholder).initialBalance("0").expiryDate(THIS_MONTH).build();

    blocked.close(LATER);
    expired.close(LATER);

    assertThat(blocked.closedAt()).contains(new ClosedAt(LATER));
    assertThat(expired.closedAt()).contains(new ClosedAt(LATER));
  }

  @Test
  void aCardWithABalanceIsNotClosed() {
    Card card = aCard(cardholder).initialBalance("0.01").build();

    assertRefusedUnchanged(card, () -> card.close(LATER), DomainCode.CARD_HAS_BALANCE);
  }

  @Test
  void closingBeforeTheIssueIsADefect() {
    Card card = aCard(cardholder).initialBalance("0").build();
    List<Object> before = stateOf(card);

    assertThatIllegalArgumentException().isThrownBy(() -> card.close(NOW.minusNanos(1_000)));
    assertThat(stateOf(card)).isEqualTo(before);
  }

  @Test
  void closingAClosedCardIsADefect() {
    Card card = aCard(cardholder).initialBalance("0").build();
    card.close(NOW);
    List<Object> before = stateOf(card);

    assertThatIllegalStateException().isThrownBy(() -> card.close(LATER));
    assertThat(stateOf(card)).isEqualTo(before);
  }

  @Test
  void theSameIssueHasTheSameCardholderAndInitialBalanceAndNoOtherExpiryDate() {
    Card card = aCard(cardholder).initialBalance("100.00").expiryDate(THIS_MONTH).build();
    Money initialBalance = Money.parse("100");

    assertThat(card.sameIssue(cardholder.id(), initialBalance, null)).isTrue();
    assertThat(card.sameIssue(cardholder.id(), initialBalance, THIS_MONTH)).isTrue();
  }

  @Test
  void anotherCardholderBalanceOrExpiryDateIsAnotherIssue() {
    Card card = aCard(cardholder).initialBalance("100.00").expiryDate(THIS_MONTH).build();
    Money initialBalance = Money.parse("100.00");
    ExpiryDate nextYear = new ExpiryDate(YearMonth.from(TODAY).plusYears(1));

    assertThat(card.sameIssue(aUser().build().id(), initialBalance, null)).isFalse();
    assertThat(card.sameIssue(cardholder.id(), Money.parse("100.01"), null)).isFalse();
    assertThat(card.sameIssue(cardholder.id(), initialBalance, nextYear)).isFalse();
  }

  private static final int STATE = 6;
  private static final int CLOSED_AT = 10;

  // Every field of the card, so a test sees a change to any of them.
  private static List<Object> stateOf(Card card) {
    return List.of(
        card.id(),
        card.cardholderId(),
        card.idempotencyKey(),
        card.number(),
        card.lastFour(),
        card.expiryDate(),
        card.state(),
        card.initialBalance(),
        card.balance(),
        card.issuedAt(),
        card.closedAt());
  }

  private static List<Object> with(List<Object> state, int field, Object value) {
    List<Object> changed = new ArrayList<>(state);
    changed.set(field, value);
    return changed;
  }

  // A refused operation gives its code and leaves every field as it was.
  private static void assertRefusedUnchanged(
      Card card, ThrowingCallable operation, DomainCode code) {
    List<Object> before = stateOf(card);

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(operation)
        .extracting(DomainException::code)
        .isEqualTo(code);
    assertThat(stateOf(card)).isEqualTo(before);
  }
}
