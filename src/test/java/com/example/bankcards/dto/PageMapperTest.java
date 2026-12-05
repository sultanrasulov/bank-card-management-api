package com.example.bankcards.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Order;

@Tag("R14")
class PageMapperTest {

  private static final Order BY_DEFAULT = Order.asc("username");

  @Test
  void withoutParametersTheFirstPageOfTwentyIsSortedByDefaultThenById() {
    Pageable pageable = PageMapper.pageRequest(null, null, null, BY_DEFAULT);

    assertThat(pageable.getPageNumber()).isZero();
    assertThat(pageable.getPageSize()).isEqualTo(20);
    assertThat(pageable.getSort()).containsExactly(Order.asc("username"), Order.asc("id"));
  }

  // Spring splits a single value at its commas and leaves repeated values whole; both read alike.
  @Test
  void aSortReadsTheSameWhetherItsValuesCameSplitOrWhole() {
    Sort split =
        PageMapper.pageRequest(0, 20, List.of("registeredAt", "desc", "username"), BY_DEFAULT)
            .getSort();
    Sort whole =
        PageMapper.pageRequest(0, 20, List.of("registeredAt,desc", "username"), BY_DEFAULT)
            .getSort();

    assertThat(split)
        .isEqualTo(whole)
        .containsExactly(Order.desc("registeredAt"), Order.asc("username"), Order.asc("id"));
  }

  @Test
  void aDirectionIsAscendingUnlessSaid() {
    assertThat(PageMapper.pageRequest(0, 20, List.of("username,asc"), BY_DEFAULT).getSort())
        .containsExactly(Order.asc("username"), Order.asc("id"));
  }

  @Test
  void theGivenPageAndSizeAreKept() {
    Pageable pageable = PageMapper.pageRequest(3, 7, List.of(), BY_DEFAULT);

    assertThat(pageable.getPageNumber()).isEqualTo(3);
    assertThat(pageable.getPageSize()).isEqualTo(7);
    assertThat(pageable.getSort()).containsExactly(Order.asc("username"), Order.asc("id"));
  }

  // The controller's check runs first; a sort that reaches here unchecked is a defect.
  @Test
  void aSortThatBreaksTheGrammarIsADefect() {
    assertThatIllegalStateException()
        .isThrownBy(() -> PageMapper.pageRequest(0, 20, List.of("asc"), BY_DEFAULT));
  }

  @Test
  void aPageIsWrittenWithItsContentAndItsPlace() {
    PageResponse<String> response =
        PageMapper.toResponse(
            new PageImpl<>(List.of(1, 2), PageRequest.of(1, 2), 5), number -> "n" + number);

    assertThat(response.content()).containsExactly("n1", "n2");
    assertThat(response.page()).isEqualTo(new PageMetadataResponse(1, 2, 5, 3));
  }

  // A word that is no direction reads as the next property, which the list's own check refuses.
  @Test
  void theGrammarIsAPropertyFollowedByAnOptionalDirection() {
    assertThat(Sorts.orders(List.of("a,desc,b,c,asc")))
        .containsExactly(Order.desc("a"), Order.asc("b"), Order.asc("c"));
    assertThat(Sorts.orders(List.of("desc"))).isNull();
    assertThat(Sorts.orders(List.of("a,"))).isNull();
    assertThat(Sorts.orders(List.of(""))).isNull();
  }
}
