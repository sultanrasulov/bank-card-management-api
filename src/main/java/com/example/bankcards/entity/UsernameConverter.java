package com.example.bankcards.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.jspecify.annotations.Nullable;

/** Stores a username as its text. */
@Converter(autoApply = true)
public final class UsernameConverter implements AttributeConverter<Username, String> {

  @Override
  public @Nullable String convertToDatabaseColumn(@Nullable Username value) {
    return value == null ? null : value.value();
  }

  @Override
  public @Nullable Username convertToEntityAttribute(@Nullable String text) {
    return text == null ? null : new Username(text);
  }
}
