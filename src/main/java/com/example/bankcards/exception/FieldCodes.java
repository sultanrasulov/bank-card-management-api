package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The code of each broken field, read from the name of the constraint it breaks. Names, not types:
 * the constraints live in {@code dto}, which the error boundary does not depend on; a test checks
 * that every constraint used there has a code.
 */
final class FieldCodes {

  private static final Map<String, FieldCode> BY_CONSTRAINT =
      Map.of(
          "NotNull", FieldCode.of(ErrorCode.FIELD_REQUIRED),
          "Min", FieldCode.of(ErrorCode.FIELD_OUT_OF_RANGE),
          "Max", FieldCode.of(ErrorCode.FIELD_OUT_OF_RANGE),
          "ValidSort", FieldCode.of(ErrorCode.FIELD_OUT_OF_RANGE),
          "ValidUsernamePrefix", FieldCode.of(DomainCode.USERNAME_INVALID),
          "ValidIdentifier", FieldCode.of(DomainCode.IDENTIFIER_INVALID),
          "ValidUsername", FieldCode.of(DomainCode.USERNAME_INVALID),
          "ValidPassword", FieldCode.of(DomainCode.PASSWORD_INVALID));

  private FieldCodes() {}

  /** The code of a constraint, or null for a constraint the mapping lacks. */
  static @Nullable FieldCode of(String constraint) {
    return BY_CONSTRAINT.get(constraint);
  }

  /** A field's code with the detail written for it. */
  record FieldCode(String code, String detail) {

    static FieldCode of(ErrorCode code) {
      return new FieldCode(code.code(), code.detail());
    }

    static FieldCode of(DomainCode code) {
      return new FieldCode(code.code(), DomainCodes.detail(code));
    }
  }
}
