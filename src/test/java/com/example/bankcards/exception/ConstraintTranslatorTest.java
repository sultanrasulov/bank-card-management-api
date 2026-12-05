package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.entity.DomainCode;
import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

/** A broken constraint is known by its name, whatever language the server writes its message in. */
@Tag("R15")
class ConstraintTranslatorTest {

  @Test
  void aServerThatAnswersInRussianIsReadByTheConstraintField() {
    DataIntegrityViolationException violation =
        violation(
            serverError(
                "повторяющееся значение ключа нарушает ограничение уникальности"
                    + " «uq_users_username»",
                "uq_users_username"),
            null);

    assertThat(ConstraintTranslator.translate(violation)).isEqualTo(DomainCode.DUPLICATE_USERNAME);
  }

  // Hibernate's name, parsed from English text, is read only when the driver's error is absent.
  @Test
  void withoutTheDriversErrorHibernatesNameIsRead() {
    DataIntegrityViolationException violation =
        violation(new SQLException("duplicate key", "23505"), "uq_users_username");

    assertThat(ConstraintTranslator.translate(violation)).isEqualTo(DomainCode.DUPLICATE_USERNAME);
  }

  @Test
  void theDriversNameWinsOverHibernates() {
    DataIntegrityViolationException violation =
        violation(serverError("duplicate key", "uq_users_username"), "ck_users_username");

    assertThat(ConstraintTranslator.translate(violation)).isEqualTo(DomainCode.DUPLICATE_USERNAME);
  }

  @Test
  void aNameOutsideTheMappingIsUnknown() {
    DataIntegrityViolationException violation =
        violation(serverError("new row violates check constraint", "ck_users_username"), null);

    assertThat(ConstraintTranslator.translate(violation)).isNull();
  }

  @Test
  void anErrorWithoutANameIsUnknown() {
    DataIntegrityViolationException violation =
        new DataIntegrityViolationException("not null", new SQLException("null value", "23502"));

    assertThat(ConstraintTranslator.translate(violation)).isNull();
  }

  private static PSQLException serverError(String message, String constraint) {
    return new PSQLException(
        new ServerErrorMessage("SОШИБКА\0VERROR\0C23505\0M" + message + "\0n" + constraint + "\0"));
  }

  private static DataIntegrityViolationException violation(
      SQLException driverError, @Nullable String hibernateName) {
    return new DataIntegrityViolationException(
        "could not execute statement",
        new ConstraintViolationException(
            "could not execute statement", driverError, hibernateName));
  }
}
