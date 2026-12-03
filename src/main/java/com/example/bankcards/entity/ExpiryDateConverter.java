package com.example.bankcards.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalDate;
import java.time.YearMonth;
import org.jspecify.annotations.Nullable;

/** Stores an expiry month as its first day, so "expired" is one comparison of dates. */
@Converter(autoApply = true)
public final class ExpiryDateConverter implements AttributeConverter<ExpiryDate, LocalDate> {

  @Override
  public @Nullable LocalDate convertToDatabaseColumn(@Nullable ExpiryDate expiryDate) {
    return expiryDate == null ? null : expiryDate.value().atDay(1);
  }

  @Override
  public @Nullable ExpiryDate convertToEntityAttribute(@Nullable LocalDate date) {
    return date == null ? null : new ExpiryDate(YearMonth.from(date));
  }
}
