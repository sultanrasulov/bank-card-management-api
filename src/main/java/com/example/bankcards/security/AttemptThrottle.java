package com.example.bankcards.security;

import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * Counts attempts in memory, per key, in a window that slides on the shared clock. An attempt is
 * reserved when it starts, before any password is checked, so attempts made in parallel cannot pass
 * a limit together. No key is a username alone, so no one locks a user out from another address. It
 * serves one instance of the service.
 */
public final class AttemptThrottle {

  private static final String OCTET = "(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)";
  // An octet above 255 is no literal, and the JDK would look the string up as a name.
  private static final Pattern IPV4 = Pattern.compile(OCTET + "(\\." + OCTET + "){3}");
  private static final String IPV6_CHARACTERS = "0123456789abcdefABCDEF:.";

  private final ThrottleSettings settings;
  private final Clock clock;
  private final ReentrantLock lock = new ReentrantLock();
  // In the order of each key's last attempt, a refused one included, so the key attacked right now
  // is the last a full store forgets.
  private final LinkedHashMap<String, ArrayDeque<Instant>> attempts = new LinkedHashMap<>();

  public AttemptThrottle(ThrottleSettings settings, Clock clock) {
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Reserves a login attempt of a username from a client address.
   *
   * @throws TooManyAttemptsException when the pair or the address has used its attempts
   */
  public LoginAttempt reserveLogin(Username username, String address) {
    String client = clientKey(address);
    String pair = "login:" + username.value() + " " + client;
    String fromAddress = "login:" + client;
    lock.lock();
    try {
      Instant now = clock.instant();
      reserve(pair, settings.pairLimit(), now, "pair");
      try {
        reserve(fromAddress, settings.addressLimit(), now, "address");
      } catch (TooManyAttemptsException refused) {
        giveBack(pair, now);
        throw refused;
      }
      return new LoginAttempt(pair, fromAddress, now);
    } finally {
      lock.unlock();
    }
  }

  /**
   * Reserves an attempt of a user to change their own password from a client address. It is never
   * given back: a success ends the token that made it, and a thief holding a token cannot use up
   * the owner's attempts from another address.
   *
   * @throws TooManyAttemptsException when the user has used their attempts from this address
   */
  public void reservePasswordChange(UserId user, String address) {
    String pair = "password:" + user.value() + " " + clientKey(address);
    try {
      reservePair(pair);
    } catch (TooManyAttemptsException refused) {
      SecurityAudit.passwordChangeThrottled();
      throw refused;
    }
  }

  /** A login that succeeded: its pair starts again, and its address counts only failures. */
  public void succeeded(LoginAttempt attempt) {
    lock.lock();
    try {
      attempts.remove(attempt.pair());
      giveBack(attempt.address(), attempt.at());
    } finally {
      lock.unlock();
    }
  }

  /**
   * An attempt that ended in a fault of the service: it checked no password, so it is no failure.
   */
  public void release(LoginAttempt attempt) {
    lock.lock();
    try {
      giveBack(attempt.pair(), attempt.at());
      giveBack(attempt.address(), attempt.at());
    } finally {
      lock.unlock();
    }
  }

  /** Forgets every attempt. */
  public void clear() {
    lock.lock();
    try {
      attempts.clear();
    } finally {
      lock.unlock();
    }
  }

  int size() {
    lock.lock();
    try {
      return attempts.size();
    } finally {
      lock.unlock();
    }
  }

  // The event of a refusal is written by the caller, after the lock is released.
  private void reservePair(String pair) {
    lock.lock();
    try {
      reserve(pair, settings.pairLimit(), clock.instant(), "pair");
    } finally {
      lock.unlock();
    }
  }

  private void reserve(String key, int limit, Instant now, String reason) {
    ArrayDeque<Instant> times = attempts.remove(key);
    if (times == null) {
      makeRoom(now);
      times = new ArrayDeque<>();
    }
    times.removeIf(time -> expired(time, now));
    if (times.size() >= limit) {
      Instant oldest = times.getFirst();
      attempts.put(key, times);
      throw new TooManyAttemptsException(retryAfter(oldest, now), reason);
    }
    times.addLast(now);
    attempts.put(key, times);
  }

  private void giveBack(String key, Instant at) {
    ArrayDeque<Instant> times = attempts.get(key);
    if (times != null) {
      times.removeLastOccurrence(at);
      if (times.isEmpty()) {
        attempts.remove(key);
      }
    }
  }

  // A refusal moves its key to the end without a new instant, and a reservation given back takes
  // its instant away, so an expired key may sit behind live ones: a full store looks at every key
  // before it forgets a live one, the one whose last attempt is the oldest.
  private void makeRoom(Instant now) {
    if (attempts.size() < settings.maxEntries()) {
      return;
    }
    attempts.values().removeIf(times -> times.isEmpty() || expired(times.getLast(), now));
    if (attempts.size() >= settings.maxEntries()) {
      Iterator<ArrayDeque<Instant>> oldest = attempts.values().iterator();
      oldest.next();
      oldest.remove();
    }
  }

  private boolean expired(Instant attempt, Instant now) {
    return !now.isBefore(attempt.plus(settings.window()));
  }

  // Whole seconds, rounded up, so a client that waits them finds the attempt free.
  private Duration retryAfter(Instant oldest, Instant now) {
    Duration left = Duration.between(now, oldest.plus(settings.window()));
    long seconds = left.toSeconds() + (left.toNanosPart() > 0 ? 1 : 0);
    return Duration.ofSeconds(Math.max(1, seconds));
  }

  // One client usually holds a whole IPv6 /64, so the prefix is its key; an IPv4-mapped address
  // is its IPv4 address. Only a literal is parsed, so no name is ever looked up.
  static String clientKey(String address) {
    if (!IPV4.matcher(address).matches() && !isIpv6Literal(address)) {
      throw new IllegalArgumentException("A client address is an IP literal");
    }
    try {
      InetAddress parsed = InetAddress.getByName(address);
      if (parsed instanceof Inet6Address) {
        byte[] prefix = parsed.getAddress();
        Arrays.fill(prefix, 8, prefix.length, (byte) 0);
        return InetAddress.getByAddress(prefix).getHostAddress() + "/64";
      }
      return parsed.getHostAddress();
    } catch (UnknownHostException malformed) {
      throw new IllegalArgumentException("A client address is an IP literal", malformed);
    }
  }

  // Characters, not a regular expression: a pattern of optional runs around the colon backtracks
  // without bound on a long string. A zone, such as %eth0, follows the address.
  private static boolean isIpv6Literal(String address) {
    int zone = address.indexOf('%');
    String digits = zone < 0 ? address : address.substring(0, zone);
    return digits.indexOf(':') >= 0
        && digits.chars().allMatch(character -> IPV6_CHARACTERS.indexOf(character) >= 0);
  }

  /** A reserved login attempt, which a success gives back. */
  public record LoginAttempt(String pair, String address, Instant at) {}
}
