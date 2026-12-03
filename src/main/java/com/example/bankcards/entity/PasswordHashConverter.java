package com.example.bankcards.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.jspecify.annotations.Nullable;

/** Stores a password hash as its text. */
@Converter(autoApply = true)
public final class PasswordHashConverter implements AttributeConverter<PasswordHash, String> {

  @Override
  public @Nullable String convertToDatabaseColumn(@Nullable PasswordHash value) {
    return value == null ? null : value.value();
  }

  @Override
  public @Nullable PasswordHash convertToEntityAttribute(@Nullable String text) {
    return text == null ? null : new PasswordHash(text);
  }
}
