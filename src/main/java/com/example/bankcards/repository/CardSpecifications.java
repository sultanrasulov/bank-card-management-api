package com.example.bankcards.repository;

import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardState;
import com.example.bankcards.entity.UserId;
import org.springframework.data.jpa.domain.Specification;

/** The filters of card queries, combined with {@code and}. */
public final class CardSpecifications {

  private CardSpecifications() {}

  public static Specification<Card> heldBy(UserId cardholderId) {
    return (card, query, builder) -> builder.equal(card.get("cardholderId"), cardholderId);
  }

  public static Specification<Card> inState(CardState state) {
    return (card, query, builder) -> builder.equal(card.get("state"), state);
  }
}
