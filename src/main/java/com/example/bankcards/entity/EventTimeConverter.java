package com.example.bankcards.entity;

import jakarta.persistence.AttributeConverter;
import java.time.Instant;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/** Stores an event time as its instant; each event's subclass names how to wrap it again. */
public abstract class EventTimeConverter<T extends EventTime>
    implements AttributeConverter<T, Instant> {

  private final Function<Instant, T> wrap;

  protected EventTimeConverter(Function<Instant, T> wrap) {
    this.wrap = wrap;
  }

  @Override
  public @Nullable Instant convertToDatabaseColumn(@Nullable T time) {
    return time == null ? null : time.value();
  }

  @Override
  public @Nullable T convertToEntityAttribute(@Nullable Instant value) {
    return value == null ? null : wrap.apply(value);
  }
}
