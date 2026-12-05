package com.example.bankcards.exception;

import com.example.bankcards.entity.DomainCode;
import org.springframework.http.HttpStatus;

/**
 * What a domain code answers over HTTP: the status of its category and a detail for people. The
 * switches cover every constant, so a new code without a detail does not compile. The detail of a
 * code that names a field reads after the field's name, as in "amount must be …".
 */
final class DomainCodes {

  private DomainCodes() {}

  static HttpStatus status(DomainCode.Category category) {
    return switch (category) {
      case INVALID -> HttpStatus.BAD_REQUEST;
      case NOT_FOUND -> HttpStatus.NOT_FOUND;
      case CONFLICT -> HttpStatus.CONFLICT;
    };
  }

  static String detail(DomainCode code) {
    return switch (code) {
      case BALANCE_LIMIT_EXCEEDED -> "The card's balance would exceed the largest amount it holds";
      case CARD_HAS_BALANCE -> "The card still holds money";
      case CARD_NOT_ACTIVE -> "The card is not active";
      case CARD_NOT_BLOCKED -> "The card is not blocked";
      case CARDHOLDER_NOT_ACTIVE -> "The cardholder is suspended";
      case CARDHOLDER_NOT_CUSTOMER -> "The user is not a cardholder";
      case DUPLICATE_USERNAME -> "Another user has this username";
      case EXPIRY_DATE_IN_PAST -> "The expiry date has passed";
      case IDENTIFIER_INVALID -> "must be a UUID other than the nil UUID";
      case INSUFFICIENT_FUNDS -> "The card does not have enough money for this transfer";
      case INVALID_USER_STATUS_TRANSITION -> "The user's status does not allow this change";
      case LAST_ACTIVE_ADMIN -> "The bank would be left without an active admin";
      case MONEY_INVALID -> "must be a decimal with at most two fraction digits";
      case NON_POSITIVE_TRANSFER_AMOUNT -> "The amount of a transfer must be positive";
      case PASSWORD_INVALID -> "must have at least 15 characters and at most 72 bytes in UTF-8";
      case SELF_MODIFICATION ->
          "An admin does not suspend or demote themselves, nor set their own password here";
      case USERNAME_INVALID ->
          "must have 3 to 50 characters, each a letter, a digit, a dot, an underscore or a hyphen";
      case USER_HOLDS_CARDS -> "The user holds an open card, so they cannot become an admin";
      case USER_NOT_FOUND -> "The user does not exist";
      case WRONG_CURRENT_PASSWORD -> "The current password is wrong";
    };
  }
}
