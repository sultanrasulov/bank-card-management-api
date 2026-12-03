package com.example.bankcards.entity;

import java.time.Instant;
import java.util.Objects;

/** A user was registered. */
public record RegisteredAt(Instant value) implements EventTime {

  public RegisteredAt {
    Objects.requireNonNull(value, "value");
  }
}
