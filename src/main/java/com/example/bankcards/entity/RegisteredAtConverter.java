package com.example.bankcards.entity;

import jakarta.persistence.Converter;

@Converter(autoApply = true)
public final class RegisteredAtConverter extends EventTimeConverter<RegisteredAt> {

  public RegisteredAtConverter() {
    super(RegisteredAt::new);
  }
}
