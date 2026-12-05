package com.example.bankcards.repository;

import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.UserId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardRepository
    extends JpaRepository<Card, CardId>, JpaSpecificationExecutor<Card> {

  List<Card> findByCardholderId(UserId cardholderId);

  /** Whether the user holds a card that is not closed. */
  boolean existsByCardholderIdAndClosedAtIsNull(UserId cardholderId);

  /**
   * Whether a card number is taken, asked by its keyed hash. The hash answers this one question and
   * is no part of the card, so its table has no entity.
   */
  @Query(
      value = "select exists (select 1 from card_number_hashes where number_hash = :numberHash)",
      nativeQuery = true)
  boolean existsByNumberHash(@Param("numberHash") byte[] numberHash);

  /**
   * Records the keyed hash of a card's number, after the card's row is flushed. A number drawn
   * twice meets the table's unique key.
   */
  @Modifying
  @Query(
      value = "insert into card_number_hashes (card_id, number_hash) values (:cardId, :numberHash)",
      nativeQuery = true)
  void insertNumberHash(@Param("cardId") CardId cardId, @Param("numberHash") byte[] numberHash);
}
