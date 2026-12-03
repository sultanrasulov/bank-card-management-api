package com.example.bankcards.entity;

import java.io.Serializable;
import java.util.UUID;

/** A user's identity. */
public record UserId(UUID value) implements Serializable {

  public UserId {
    Ids.require(value);
  }
}
