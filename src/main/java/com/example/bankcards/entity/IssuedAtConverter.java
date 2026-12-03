package com.example.bankcards.entity;

import jakarta.persistence.Converter;

@Converter(autoApply = true)
public final class IssuedAtConverter extends EventTimeConverter<IssuedAt> {

  public IssuedAtConverter() {
    super(IssuedAt::new);
  }
}
