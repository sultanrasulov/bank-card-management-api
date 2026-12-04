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
 * The service's keys differ pairwise as bytes, so each keeps to one purpose and the leak of one
 * opens nothing else. An equal pair is reported on the later key of the pair, naming the other; a
 * missing or malformed key skips its comparisons, since its own constraint already names it.
 */
@Documented
@Constraint(validatedBy = DistinctKeys.Validator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@interface DistinctKeys {

  String message() default "the keys must differ";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};

  /** Compares the decoded keys. */
  final class Validator implements ConstraintValidator<DistinctKeys, BankProperties> {

    @Override
    public boolean isValid(@Nullable BankProperties settings, ConstraintValidatorContext context) {
      if (settings == null) {
        return true;
      }
      byte @Nullable [] encryptionKey = Base64UrlKey.decode(settings.card().encryptionKey());
      byte @Nullable [] hashKey = Base64UrlKey.decode(settings.card().hashKey());
      byte @Nullable [] signingKey = Base64UrlKey.decode(settings.token().signingKey());
      context.disableDefaultConstraintViolation();
      boolean distinct = true;
      if (equal(hashKey, encryptionKey)) {
        refuse(context, "card", "hashKey", "card encryption key");
        distinct = false;
      }
      if (equal(signingKey, encryptionKey)) {
        refuse(context, "token", "signingKey", "card encryption key");
        distinct = false;
      }
      if (equal(signingKey, hashKey)) {
        refuse(context, "token", "signingKey", "card hash key");
        distinct = false;
      }
      return distinct;
    }

    private static boolean equal(byte @Nullable [] one, byte @Nullable [] other) {
      return one != null && other != null && MessageDigest.isEqual(one, other);
    }

    private static void refuse(
        ConstraintValidatorContext context, String group, String key, String other) {
      context
          .buildConstraintViolationWithTemplate("must differ from the " + other)
          .addPropertyNode(group)
          .addPropertyNode(key)
          .addConstraintViolation();
    }
  }
}
