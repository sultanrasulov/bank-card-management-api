package com.example.bankcards.dto;

import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

/** Reads the paging parameters of a list, and writes one of its pages. */
public final class PageMapper {

  static final int MAX_SIZE = 100;
  // The offset JPA takes, page times size, is an int.
  static final int MAX_PAGE = Integer.MAX_VALUE / MAX_SIZE;

  private static final int FIRST_PAGE = 0;
  private static final int DEFAULT_SIZE = 20;
  // The last key of every sort: rows that tie on the asked keys keep one order across pages.
  private static final Order BY_ID = Order.asc("id");

  private PageMapper() {}

  /**
   * The page asked for, checked by the controller already: the first page of twenty by default,
   * sorted as asked or by the list's default order, then by identifier.
   */
  public static PageRequest pageRequest(
      @Nullable Integer page,
      @Nullable Integer size,
      @Nullable List<String> sort,
      Order byDefault) {
    List<Order> orders = sort == null || sort.isEmpty() ? List.of(byDefault) : Sorts.orders(sort);
    if (orders == null) {
      throw new IllegalStateException("A sort reached the page without its check");
    }
    return PageRequest.of(
        page == null ? FIRST_PAGE : page,
        size == null ? DEFAULT_SIZE : size,
        Sort.by(orders).and(Sort.by(BY_ID)));
  }

  public static <T, R> PageResponse<R> toResponse(
      Page<T> page, Function<? super T, ? extends R> mapper) {
    List<R> content = page.getContent().stream().<R>map(mapper).toList();
    return new PageResponse<>(
        content,
        new PageMetadataResponse(
            page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
  }
}
