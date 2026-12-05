package com.example.bankcards.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A sort of a list by its own properties only, each optionally followed by {@code asc} or {@code
 * desc}. A missing sort is left to the list's default.
 */
@Documented
@Constraint(validatedBy = ValidSortValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidSort {

  /** The properties the list may be sorted by. */
  String[] value();

  String message() default "must name a property of the list, optionally followed by asc or desc";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
