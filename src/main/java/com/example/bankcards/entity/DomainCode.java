package com.example.bankcards.entity;

/**
 * Every error the domain reports, each with the stable code a client reads and its category, from
 * which the error boundary takes the status.
 */
public enum DomainCode {
  BALANCE_LIMIT_EXCEEDED("card.balance_limit_exceeded", Category.CONFLICT),
  CARD_HAS_BALANCE("card.has_balance", Category.CONFLICT),
  CARD_NOT_ACTIVE("card.not_active", Category.CONFLICT),
  CARD_NOT_BLOCKED("card.not_blocked", Category.CONFLICT),
  CARDHOLDER_NOT_ACTIVE("user.cardholder_not_active", Category.CONFLICT),
  CARDHOLDER_NOT_CUSTOMER("user.cardholder_not_customer", Category.CONFLICT),
  DUPLICATE_USERNAME("user.duplicate_username", Category.CONFLICT),
  EXPIRY_DATE_IN_PAST("card.expiry_date_in_past", Category.INVALID),
  IDENTIFIER_INVALID("identifier.invalid", Category.INVALID),
  INSUFFICIENT_FUNDS("card.insufficient_funds", Category.CONFLICT),
  INVALID_USER_STATUS_TRANSITION("user.invalid_status_transition", Category.CONFLICT),
  LAST_ACTIVE_ADMIN("user.last_active_admin", Category.CONFLICT),
  MONEY_INVALID("money.invalid", Category.INVALID),
  NON_POSITIVE_TRANSFER_AMOUNT("transfer.non_positive_amount", Category.INVALID),
  PASSWORD_INVALID("password.invalid", Category.INVALID),
  SELF_MODIFICATION("user.self_modification", Category.CONFLICT),
  USERNAME_INVALID("username.invalid", Category.INVALID),
  USER_HOLDS_CARDS("user.holds_cards", Category.CONFLICT),
  USER_NOT_FOUND("user.not_found", Category.NOT_FOUND),
  WRONG_CURRENT_PASSWORD("auth.wrong_current_password", Category.INVALID);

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
