package com.example.bankcards.entity;

import static com.example.bankcards.Builders.NOW;
import static com.example.bankcards.Builders.TODAY;
import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.YearMonth;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R1")
@Tag("R22")
class CardTest {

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
}
