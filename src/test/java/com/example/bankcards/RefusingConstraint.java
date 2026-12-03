package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.Objects;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

/** The name of the constraint PostgreSQL refused a write with, read from the server's error. */
public final class RefusingConstraint {

  private RefusingConstraint() {}

  public static String of(ThrowingCallable write) {
    DataIntegrityViolationException refusal =
        assertThatExceptionOfType(DataIntegrityViolationException.class).isThrownBy(write).actual();
    assertThat(refusal.getMostSpecificCause()).isInstanceOf(PSQLException.class);
    ServerErrorMessage message =
        Objects.requireNonNull(
            ((PSQLException) refusal.getMostSpecificCause()).getServerErrorMessage());
    return String.valueOf(message.getConstraint());
  }
}
