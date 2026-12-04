package com.example.bankcards.dto;

import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Password;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/** Checks a password by building it, so the rule lives once, in the domain. */
public final class ValidPasswordValidator implements ConstraintValidator<ValidPassword, String> {

  @Override
  public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
    if (value == null) {
      return true;
    }
    try {
      new Password(value);
      return true;
    } catch (DomainException invalid) {
      return false;
    }
  }
}
