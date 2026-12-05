package com.example.bankcards.config;

import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Password;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.jspecify.annotations.Nullable;

/**
 * A secret that the domain accepts as a password, checked when the service starts, so a password
 * out of rule never reaches its first hash. A missing value passes, so {@code @NotNull} alone
 * reports it.
 */
@Documented
@Constraint(validatedBy = ValidPasswordSecret.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@interface ValidPasswordSecret {

  String message() default "must have at least 15 characters and at most 72 bytes in UTF-8";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  /** Checks the secret by building a password from it, so the rule lives once, in the domain. */
  final class Validator implements ConstraintValidator<ValidPasswordSecret, Secret> {

    @Override
    public boolean isValid(@Nullable Secret password, ConstraintValidatorContext context) {
      if (password == null) {
        return true;
      }
      try {
        new Password(password.value());
        return true;
      } catch (DomainException invalid) {
        return false;
      }
    }
  }
}
