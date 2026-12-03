package com.example.bankcards.entity;

import jakarta.persistence.Converter;

@Converter(autoApply = true)
public final class PasswordChangedAtConverter extends EventTimeConverter<PasswordChangedAt> {

  public PasswordChangedAtConverter() {
    super(PasswordChangedAt::new);
  }
}
