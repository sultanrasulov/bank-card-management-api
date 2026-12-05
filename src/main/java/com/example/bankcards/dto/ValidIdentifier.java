package com.example.bankcards.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** An identifier that the domain accepts. A missing value is left to {@code @NotNull}. */
@Documented
@Constraint(validatedBy = ValidIdentifierValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidIdentifier {

  String message() default "must be a valid identifier";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
