package com.example.bankcards.entity;

/** What a card is on a given day: its state, unless its expiry date has passed. */
public enum CardStatus {
  ACTIVE,
  BLOCKED,
  EXPIRED
}
