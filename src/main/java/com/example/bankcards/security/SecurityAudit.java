package com.example.bankcards.security;

import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.UserId;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;

/**
 * The security events of the filter chain and of login, written to the one audit logger. The
 * request id, the client address and, once known, the caller's id come from the MDC, so an event
 * never sets them again: a name written twice would break the structured line. Login runs before
 * anyone is authenticated, so its events name the account themselves.
 */
final class SecurityAudit {

  private static final Logger audit = LoggerFactory.getLogger("audit");

  private SecurityAudit() {}

  /** A presented token was refused; its user is named when the token names a valid one. */
  static void tokenRefused(TokenRefusal reason, @Nullable UserId user) {
    LoggingEventBuilder event =
        audit
            .atInfo()
            .addKeyValue("event.action", "token.refused")
            .addKeyValue("event.reason", reason.code());
    if (user != null) {
      event = event.addKeyValue(UserIdFilter.USER_ID, user.value().toString());
    }
    event.log("Refused a token: {}", reason.code());
  }

  /** An authenticated caller asked for a path its role does not reach. */
  static void accessDenied(String path, Role role) {
    audit
        .atInfo()
        .addKeyValue("event.action", "access.denied")
        .addKeyValue("url.path", path)
        .addKeyValue("user.roles", role.name())
        .log("Denied access to {}", path);
  }

  /** A user logged in. */
  static void loginSucceeded(UserId user) {
    audit
        .atInfo()
        .addKeyValue("event.action", "login.succeeded")
        .addKeyValue(UserIdFilter.USER_ID, user.value().toString())
        .log("Logged in");
  }

  /**
   * A login failed. The account is named only when the username matched one: an unknown username
   * may be a password typed into the wrong field, so it is never written.
   */
  static void loginFailed(@Nullable UserId user) {
    LoggingEventBuilder event = audit.atInfo().addKeyValue("event.action", "login.failed");
    if (user != null) {
      event = event.addKeyValue(UserIdFilter.USER_ID, user.value().toString());
    }
    event.log("A login failed");
  }

  // The caller and the address are in the MDC, since the caller's token was checked.
  static void passwordChangeThrottled() {
    audit
        .atInfo()
        .addKeyValue("event.action", "password.change_throttled")
        .log("A password change was throttled");
  }

  // Before any user is read, so the event names only the address, which the MDC holds.
  static void loginThrottled(String reason) {
    audit
        .atInfo()
        .addKeyValue("event.action", "login.throttled")
        .addKeyValue("event.reason", reason)
        .log("A login was throttled");
  }
}
