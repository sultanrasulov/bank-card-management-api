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
import java.security.MessageDigest;
import org.jspecify.annotations.Nullable;

/**
 * The two card keys differ as bytes, so each keeps to one purpose. A missing or malformed key skips
 * the comparison: its own constraint already names it.
 */
@Documented
@Constraint(validatedBy = DistinctKeys.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface DistinctKeys {

  String message() default "the encryption key and the hash key must differ";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  /** Compares the decoded keys. */
  final class Validator implements ConstraintValidator<DistinctKeys, BankProperties.Card> {

    @Override
    public boolean isValid(BankProperties.@Nullable Card card, ConstraintValidatorContext context) {
      if (card == null) {
        return true;
      }
      byte[] encryptionKey = Base64UrlKey.decode(card.encryptionKey());
      byte[] hashKey = Base64UrlKey.decode(card.hashKey());
      return encryptionKey == null
          || hashKey == null
          || !MessageDigest.isEqual(encryptionKey, hashKey);
    }
  }
}
