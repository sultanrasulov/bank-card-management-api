package com.example.bankcards.entity;

/**
 * Every error the domain reports, each with the stable code a client reads and its category, from
 * which the error boundary takes the status.
 */
public enum DomainCode {
  CARDHOLDER_NOT_ACTIVE("user.cardholder_not_active", Category.CONFLICT),
  CARDHOLDER_NOT_CUSTOMER("user.cardholder_not_customer", Category.CONFLICT),
  EXPIRY_DATE_IN_PAST("card.expiry_date_in_past", Category.INVALID),
  IDENTIFIER_INVALID("identifier.invalid", Category.INVALID),
  INVALID_USER_STATUS_TRANSITION("user.invalid_status_transition", Category.CONFLICT),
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
