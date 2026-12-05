package com.example.bankcards.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort.Order;

/** Checks a sort against the properties its list allows. */
public final class ValidSortValidator implements ConstraintValidator<ValidSort, List<String>> {

  private Set<String> allowed = Set.of();

  @Override
  public void initialize(ValidSort constraint) {
    allowed = Set.of(constraint.value());
  }

  @Override
  public boolean isValid(@Nullable List<String> values, ConstraintValidatorContext context) {
    if (values == null) {
      return true;
    }
    List<Order> orders = Sorts.orders(values);
    return orders != null
        && orders.stream().allMatch(order -> allowed.contains(order.getProperty()));
  }
}
