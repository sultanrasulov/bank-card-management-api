package com.example.bankcards.config;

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

/** A key in its one written form. A missing key passes, so {@code @NotNull} alone reports it. */
@Documented
@Constraint(validatedBy = ValidKey.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@interface ValidKey {

  String message() default "must be " + Base64UrlKey.FORM;

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  /** Checks the written form. */
  final class Validator implements ConstraintValidator<ValidKey, Secret> {

    @Override
    public boolean isValid(@Nullable Secret key, ConstraintValidatorContext context) {
      return key == null || Base64UrlKey.decode(key) != null;
    }
  }
}
