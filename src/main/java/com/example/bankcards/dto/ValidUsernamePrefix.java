package com.example.bankcards.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The start of a username, as the domain reads it. A missing value means no filter. */
@Documented
@Constraint(validatedBy = ValidUsernamePrefixValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidUsernamePrefix {

  String message() default "must be the start of a valid username";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
