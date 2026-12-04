package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaAnnotation;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.validation.Constraint;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R15")
class FieldCodesTest {

  // A constraint without a code would turn a broken field into a 500.
  @Test
  void everyConstraintUsedInTheApisRecordsHasAFieldCode() {
    Set<String> constraints =
        new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.example.bankcards.dto")
                .stream()
                .flatMap(type -> type.getFields().stream())
                .flatMap(field -> field.getAnnotations().stream())
                .map(JavaAnnotation::getRawType)
                .filter(type -> type.reflect().isAnnotationPresent(Constraint.class))
                .map(JavaClass::getSimpleName)
                .collect(Collectors.toSet());

    assertThat(constraints).contains("NotNull", "ValidUsername", "ValidPassword");
    assertThat(constraints)
        .allSatisfy(constraint -> assertThat(FieldCodes.of(constraint)).as(constraint).isNotNull());
    assertThat(constraints)
        .allSatisfy(constraint ->
            assertThat(ErrorCatalog.fieldCodes())
                .as(constraint)
                .contains(Objects.requireNonNull(FieldCodes.of(constraint)).code()));
  }

  @Test
  void aConstraintWithoutACodeHasNone() {
    assertThat(FieldCodes.of("Pattern")).isNull();
  }
}
