package com.example.bankcards.entity;

/**
 * Every error the domain reports, each with the stable code a client reads and its category, from
 * which the error boundary takes the status.
 */
public enum DomainCode {
  IDENTIFIER_INVALID("identifier.invalid", Category.INVALID),
  MONEY_INVALID("money.invalid", Category.INVALID),
  USERNAME_INVALID("username.invalid", Category.INVALID);

  /** Whether the input is wrong, the object absent, or the action impossible in its state. */
  public enum Category {
    INVALID,
    NOT_FOUND,
    CONFLICT
  }

  private final String code;
  private final Category category;

  DomainCode(String code, Category category) {
    this.code = code;
    this.category = category;
  }

  public String code() {
    return code;
  }

  public Category category() {
    return category;
  }
}
