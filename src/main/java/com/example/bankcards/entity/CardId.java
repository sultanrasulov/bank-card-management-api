package com.example.bankcards.entity;

import java.io.Serializable;
import java.util.UUID;

/** A card's identity. */
public record CardId(UUID value) implements Serializable {

  public CardId {
    Ids.require(value);
  }
}
