package com.example.bankcards.entity;

import java.time.Instant;
import java.util.Objects;

/** A card was issued. */
public record IssuedAt(Instant value) implements EventTime {

  public IssuedAt {
    Objects.requireNonNull(value, "value");
  }
}
