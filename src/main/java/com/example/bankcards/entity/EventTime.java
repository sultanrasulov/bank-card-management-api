package com.example.bankcards.entity;

import java.time.Instant;

/**
 * The moment of one business event. Each event has a type of its own, so the moment of one event
 * cannot be assigned to another.
 */
public sealed interface EventTime permits RegisteredAt, PasswordChangedAt, IssuedAt, ClosedAt {

  Instant value();

  default boolean isBefore(EventTime other) {
    return value().isBefore(other.value());
  }
}
