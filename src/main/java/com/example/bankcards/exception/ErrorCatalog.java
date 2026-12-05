package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every error code a client can read, split by where it appears: as the code of a problem, or as
 * the code of a broken field in its {@code errors}.
 */
public final class ErrorCatalog {

  // Each names the rule a field, a parameter or a header breaks, inside a request.invalid.
  private static final Set<String> FIELD =
      Set.of(
          ErrorCode.FIELD_REQUIRED.code(),
          ErrorCode.FIELD_OUT_OF_RANGE.code(),
          DomainCode.IDENTIFIER_INVALID.code(),
          DomainCode.MONEY_INVALID.code(),
          DomainCode.PASSWORD_INVALID.code(),
          DomainCode.USERNAME_INVALID.code());

  private ErrorCatalog() {}

  /** The codes a problem itself carries, sorted. */
  public static List<String> problemCodes() {
    return all().filter(code -> !FIELD.contains(code)).sorted().toList();
  }

  /** The codes of a broken field, sorted. */
  public static List<String> fieldCodes() {
    return all().filter(FIELD::contains).sorted().toList();
  }

  private static Stream<String> all() {
    return Stream.concat(
        Arrays.stream(ErrorCode.values()).map(ErrorCode::code),
        Arrays.stream(DomainCode.values()).map(DomainCode::code));
  }
}
