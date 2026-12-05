package com.example.bankcards.dto;

import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.UserId;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Checks an identifier by building one, so the rule lives once, in the domain. Every identifier
 * shares that rule, so a user's identifier checks the identifier of any aggregate.
 */
public final class ValidIdentifierValidator implements ConstraintValidator<ValidIdentifier, UUID> {

  @Override
  public boolean isValid(@Nullable UUID value, ConstraintValidatorContext context) {
    if (value == null) {
      return true;
    }
    try {
      new UserId(value);
      return true;
    } catch (DomainException invalid) {
      return false;
    }
  }
}
