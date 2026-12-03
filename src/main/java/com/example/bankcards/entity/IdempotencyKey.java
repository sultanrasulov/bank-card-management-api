package com.example.bankcards.entity;

import java.util.UUID;

/** The key a client chooses for one request, so a repeat of it creates nothing twice. */
public record IdempotencyKey(UUID value) {

  public IdempotencyKey {
    Ids.require(value);
  }
}
