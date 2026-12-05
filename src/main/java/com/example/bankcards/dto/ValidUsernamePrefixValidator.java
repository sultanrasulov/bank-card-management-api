package com.example.bankcards.dto;

import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Username;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/** Checks a prefix by building it, so the rule lives once, in the domain. */
public final class ValidUsernamePrefixValidator
    implements ConstraintValidator<ValidUsernamePrefix, String> {

  @Override
  public boolean isValid(@Nullable String value, ConstraintValidatorContext context) {
    if (value == null) {
      return true;
    }
    try {
      new Username.Prefix(value);
      return true;
    } catch (DomainException invalid) {
      return false;
    }
  }
}
