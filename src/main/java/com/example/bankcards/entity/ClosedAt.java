package com.example.bankcards.entity;

import java.time.Instant;
import java.util.Objects;

/** A card was closed. */
public record ClosedAt(Instant value) implements EventTime {

  public ClosedAt {
    Objects.requireNonNull(value, "value");
  }
}
