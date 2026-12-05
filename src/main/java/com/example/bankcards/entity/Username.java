package com.example.bankcards.entity;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** A user's name, the same whatever its case: {@code Admin} and {@code admin} are one user. */
public record Username(String value) {

  private static final Pattern RULE = Pattern.compile("[a-z0-9._-]{3,50}");

  public Username {
    Objects.requireNonNull(value, "value");
    // Locale.ROOT: under a Turkish default locale, toLowerCase() turns I into a dotless i.
    value = value.toLowerCase(Locale.ROOT);
    // Checked after lowering: the rule describes the stored name, and lowering can change a
    // character's kind and the length of the text.
    if (!RULE.matcher(value).matches()) {
      throw new DomainException(DomainCode.USERNAME_INVALID);
    }
  }

  /**
   * The start of a name, as the list of users is filtered by: one to fifty characters of a name's
   * alphabet, lowered as a name is, so {@code A} finds {@code admin}.
   */
  public record Prefix(String value) {

    private static final Pattern RULE = Pattern.compile("[a-z0-9._-]{1,50}");

    public Prefix {
      Objects.requireNonNull(value, "value");
      value = value.toLowerCase(Locale.ROOT);
      if (!RULE.matcher(value).matches()) {
        throw new DomainException(DomainCode.USERNAME_INVALID);
      }
    }
  }
}
