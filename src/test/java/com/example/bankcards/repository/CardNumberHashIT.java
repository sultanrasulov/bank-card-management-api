package com.example.bankcards.repository;

import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.IntegrationTest;
import com.example.bankcards.RefusingConstraint;
import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.User;
import com.example.bankcards.util.KeyedHash;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@Tag("R16")
class CardNumberHashIT {

  @Autowired private UserRepository users;
  @Autowired private CardRepository cards;
  @Autowired private KeyedHash cardNumberHash;
  @Autowired private TransactionTemplate transaction;

  @Test
  void aHashWrittenForACardIsFoundAndAnUnknownOneIsNot() {
    Card card = issuedCard();
    byte[] hash = cardNumberHash.hash(card.number().digits());

    transaction.executeWithoutResult(status -> cards.insertNumberHash(card.id(), hash));

    assertThat(cards.existsByNumberHash(hash)).isTrue();
    assertThat(cards.existsByNumberHash(cardNumberHash.hash("4000000000000002"))).isFalse();
  }

  @Test
  void aSecondCardWithTheSameHashIsRefused() {
    Card first = issuedCard();
    Card second = issuedCard();
    byte[] hash = cardNumberHash.hash(first.number().digits());
    transaction.executeWithoutResult(status -> cards.insertNumberHash(first.id(), hash));

    assertThat(
            RefusingConstraint.of(() ->
                transaction.executeWithoutResult(
                    status -> cards.insertNumberHash(second.id(), hash))))
        .isEqualTo("uq_card_number_hashes_number_hash");
  }

  @Test
  void aHashWithoutItsCardIsRefused() {
    CardId unknown = new CardId(UUID.randomUUID());
    byte[] hash = cardNumberHash.hash("4000000000000002");

    assertThat(
            RefusingConstraint.of(() ->
                transaction.executeWithoutResult(status -> cards.insertNumberHash(unknown, hash))))
        .isEqualTo("fk_card_number_hashes_card_id");
  }

  private Card issuedCard() {
    User cardholder = users.save(aUser().build());
    return cards.save(aCard(cardholder).build());
  }
}
