package com.example.bankcards.repository;

import com.example.bankcards.entity.Card;
import com.example.bankcards.entity.CardId;
import com.example.bankcards.entity.UserId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CardRepository
    extends JpaRepository<Card, CardId>, JpaSpecificationExecutor<Card> {

  List<Card> findByCardholderId(UserId cardholderId);
}
