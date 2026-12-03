package com.example.bankcards.repository;

import com.example.bankcards.entity.CardNumber;
import com.example.bankcards.util.AesGcmCipher;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.jspecify.annotations.Nullable;

/**
 * Stores a card number encrypted. It applies itself, since the domain may not name it, and
 * Hibernate creates it through Spring, which gives it the cipher.
 */
@Converter(autoApply = true)
public final class CardNumberConverter implements AttributeConverter<CardNumber, byte[]> {

  private final AesGcmCipher cipher;

  public CardNumberConverter(AesGcmCipher cipher) {
    this.cipher = cipher;
  }

  @Override
  public byte @Nullable [] convertToDatabaseColumn(@Nullable CardNumber number) {
    return number == null ? null : cipher.encrypt(number.digits());
  }

  @Override
  public @Nullable CardNumber convertToEntityAttribute(byte @Nullable [] stored) {
    return stored == null ? null : new CardNumber(cipher.decrypt(stored));
  }
}
