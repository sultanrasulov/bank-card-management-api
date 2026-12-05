package com.example.bankcards.dto;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

/**
 * Reads the values of a list's {@code sort} parameter: each a property, optionally followed by
 * {@code asc} or {@code desc}. Spring splits a single value at its commas and leaves repeated
 * values whole, so every value is split here and the parts read as one sequence.
 */
final class Sorts {

  private static final String ASCENDING = "asc";
  private static final String DESCENDING = "desc";

  private Sorts() {}

  /** The orders the values name, or null when they break the grammar. */
  static @Nullable List<Order> orders(List<String> values) {
    List<String> words = new ArrayList<>();
    for (String value : values) {
      words.addAll(List.of(value.split(",", -1)));
    }
    List<Order> orders = new ArrayList<>();
    int next = 0;
    while (next < words.size()) {
      String property = words.get(next++);
      if (property.isEmpty() || isDirection(property)) {
        return null;
      }
      Sort.Direction direction = Sort.Direction.ASC;
      if (next < words.size() && isDirection(words.get(next))) {
        direction = words.get(next++).equals(DESCENDING) ? Sort.Direction.DESC : Sort.Direction.ASC;
      }
      orders.add(new Order(direction, property));
    }
    return orders;
  }

  private static boolean isDirection(String word) {
    return word.equals(ASCENDING) || word.equals(DESCENDING);
  }
}
