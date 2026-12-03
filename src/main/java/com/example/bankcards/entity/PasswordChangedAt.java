package com.example.bankcards.entity;

import java.time.Instant;
import java.util.Objects;

/** A user's password was set. */
public record PasswordChangedAt(Instant value) implements EventTime {

  public PasswordChangedAt {
    Objects.requireNonNull(value, "value");
  }
}
