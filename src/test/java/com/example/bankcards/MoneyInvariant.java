package com.example.bankcards;

import java.math.BigDecimal;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Money is only moved between cards, never created or lost: the balances of all cards, closed ones
 * included, add up to their initial balances.
 */
final class MoneyInvariant {

  private MoneyInvariant() {}

  static void check(JdbcTemplate jdbc) {
    // coalesce: the sum over no rows is null, not zero.
    Map<String, @Nullable Object> sums =
        jdbc.queryForMap(
            "select coalesce(sum(initial_balance), 0) as initial, coalesce(sum(balance), 0) as"
                + " balance from cards");
    BigDecimal initial = (BigDecimal) sums.get("initial");
    BigDecimal balance = (BigDecimal) sums.get("balance");
    if (initial == null || balance == null || initial.compareTo(balance) != 0) {
      throw new AssertionError(
          "The balances of all cards add up to %s, not to their initial balances, %s"
              .formatted(balance, initial));
    }
  }
}
