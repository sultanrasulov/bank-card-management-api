package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Finds the domain error a broken unique constraint stands for, by the constraint's name. A race
 * that two requests both pass the check of reaches the database, which refuses the second.
 */
final class ConstraintTranslator {

  private static final Map<String, DomainCode> BY_NAME =
      Map.of("uq_users_username", DomainCode.DUPLICATE_USERNAME);

  private ConstraintTranslator() {}

  /** The code of the broken constraint, or null for a name outside the mapping or no name. */
  static @Nullable DomainCode translate(DataIntegrityViolationException violation) {
    String name = constraintName(violation);
    return name == null ? null : BY_NAME.get(name);
  }

  // The driver reads the name from a field of the server's error, whatever its language; Hibernate
  // parses it from English text, so a server that answers in Russian leaves Hibernate's name null.
  private static @Nullable String constraintName(Throwable violation) {
    String parsed = null;
    for (Throwable cause = violation; cause != null; cause = cause.getCause()) {
      if (cause instanceof PSQLException driverError) {
        ServerErrorMessage message = driverError.getServerErrorMessage();
        if (message != null && message.getConstraint() != null) {
          return message.getConstraint();
        }
      }
      if (parsed == null && cause instanceof ConstraintViolationException hibernate) {
        parsed = hibernate.getConstraintName();
      }
    }
    return parsed;
  }
}
