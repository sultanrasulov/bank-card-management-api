package com.example.bankcards.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The rules of a list's parameters, each naming the constraint whose code the client reads. */
@Tag("R14")
class ListConstraintsTest {

  private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
  private static final Validator VALIDATOR = FACTORY.getValidator();

  record Listed(
      @Nullable @ValidSort({"username", "registeredAt"}) List<String> sort,
      @Nullable @ValidUsernamePrefix String username) {}

  @AfterAll
  static void close() {
    FACTORY.close();
  }

  @ParameterizedTest
  @ValueSource(strings = {"username", "username,desc", "registeredAt,asc,username"})
  void aSortOfTheListsPropertiesIsValid(String sort) {
    assertThat(VALIDATOR.validate(new Listed(List.of(sort), null))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"passwordHash", "username,sideways", "id", "", "desc"})
  void anyOtherSortBreaksTheRule(String sort) {
    assertThat(VALIDATOR.validate(new Listed(List.of(sort), null)))
        .singleElement()
        .satisfies(violation ->
            assertThat(violation.getConstraintDescriptor().getAnnotation().annotationType())
                .isEqualTo(ValidSort.class));
  }

  @Test
  void noSortAndNoPrefixAreValid() {
    assertThat(VALIDATOR.validate(new Listed(null, null))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"ä", "", "a%"})
  void aPrefixOutsideTheAlphabetBreaksItsRule(String prefix) {
    assertThat(VALIDATOR.validate(new Listed(null, prefix)))
        .singleElement()
        .satisfies(violation ->
            assertThat(violation.getConstraintDescriptor().getAnnotation().annotationType())
                .isEqualTo(ValidUsernamePrefix.class));
  }

  @Test
  void aPrefixInAnyCaseIsValid() {
    assertThat(VALIDATOR.validate(new Listed(null, "A"))).isEmpty();
  }
}
