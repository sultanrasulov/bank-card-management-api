package com.example.bankcards.entity;

import jakarta.persistence.Converter;

@Converter(autoApply = true)
public final class ClosedAtConverter extends EventTimeConverter<ClosedAt> {

  public ClosedAtConverter() {
    super(ClosedAt::new);
  }
}
