package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.example.bankcards.MutableClock;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * Login attempts are counted per username and address, and per address, in a window that slides on
 * the shared clock; a key past its limit refuses until its oldest attempt leaves the window.
 */
@Tag("R4")
@Tag("R15")
@ExtendWith(OutputCaptureExtension.class)
class AttemptThrottleTest {

  private static final String ADDRESS = "192.0.2.1";
  private static final Duration WINDOW = Duration.ofMinutes(15);
  private static final Username ANNA = new Username("anna");
  private static final UserId ANNAS_ID = new UserId(UUID.randomUUID());

  private final MutableClock clock = new MutableClock();
  private final AttemptThrottle throttle = throttle(5, 50, 10_000);

  @Test
  void theSixthAttemptOfAPairIsRefusedUntilTheFirstLeavesTheWindow() {
    reserve(5, ANNA, ADDRESS);

    TooManyAttemptsException refused = refusal(ANNA, ADDRESS);

    assertThat(refused.getStatusCode().value()).isEqualTo(429);
    assertThat(refused.getHeaders().getFirst("Retry-After")).isEqualTo("900");
    assertThat(refusal(new Username("Anna"), ADDRESS)).isNotNull();
    assertThatNoException().isThrownBy(() -> throttle.reserveLogin(ANNA, "192.0.2.2"));
  }

  @Test
  void theFiftyFirstAttemptOfAnAddressAcrossUsernamesIsRefused() {
    for (int i = 0; i < 50; i++) {
      throttle.reserveLogin(new Username("user" + i), ADDRESS);
    }

    assertThat(refusal(new Username("user50"), ADDRESS)).isNotNull();
    assertThatNoException().isThrownBy(() -> throttle.reserveLogin(ANNA, "192.0.2.2"));
  }

  // The window slides: an attempt counts until the window has passed since it, to the instant.
  @Test
  void movingTheClockPastTheWindowFreesTheKey() {
    reserve(5, ANNA, ADDRESS);
    clock.advance(WINDOW.minusMillis(1));
    assertThat(refusal(ANNA, ADDRESS)).isNotNull();

    clock.advance(Duration.ofMillis(1));

    assertThatNoException().isThrownBy(() -> throttle.reserveLogin(ANNA, ADDRESS));
  }

  @ParameterizedTest
  @CsvSource({"1, 900", "899999, 1", "1000, 899", "1001, 899"})
  void retryAfterRoundsUpAndIsNeverZero(long millisLater, String seconds) {
    reserve(5, ANNA, ADDRESS);
    clock.advance(Duration.ofMillis(millisLater));

    assertThat(refusal(ANNA, ADDRESS).getHeaders().getFirst("Retry-After")).isEqualTo(seconds);
  }

  // Two more attempts of the pair pass only if the success reset it, and only if it did not
  // count against the address; the address still counts the three failures.
  @Test
  void aSuccessResetsItsPairAndDoesNotCountAgainstItsAddress() {
    AttemptThrottle small = throttle(2, 3, 10_000);
    small.reserveLogin(ANNA, ADDRESS);
    AttemptThrottle.LoginAttempt success = small.reserveLogin(ANNA, ADDRESS);

    small.succeeded(success);

    small.reserveLogin(ANNA, ADDRESS);
    small.reserveLogin(ANNA, ADDRESS);
    assertThat(refusal(small, new Username("boris"), ADDRESS)).isNotNull();
  }

  @Test
  void aKeyThatRefusesGivesTheOtherKeysReservationBack() {
    AttemptThrottle small = throttle(2, 3, 10_000);
    Username boris = new Username("boris");
    AttemptThrottle.LoginAttempt first = small.reserveLogin(boris, ADDRESS);
    small.reserveLogin(boris, ADDRESS);
    small.reserveLogin(ANNA, ADDRESS);
    assertThat(refusal(small, ANNA, ADDRESS)).isNotNull();

    small.succeeded(first);

    assertThatNoException().isThrownBy(() -> small.reserveLogin(ANNA, ADDRESS));
  }

  @ParameterizedTest
  @CsvSource({
    "2001:db8:1:2:aaaa::1, 2001:db8:1:2:bbbb::2",
    "::ffff:192.0.2.1, 192.0.2.1",
    "0:0:0:0:0:0:0:1, ::1"
  })
  void oneClientIsOneKey(String one, String other) {
    reserve(5, ANNA, one);

    assertThat(refusal(ANNA, other)).isNotNull();
  }

  // Only a literal is parsed, so a value that is a name never makes the throttle look it up.
  @ParameterizedTest
  @ValueSource(strings = {"localhost", "example.com", "1234", "", "2001:db8::g"})
  void aValueThatIsNoAddressLiteralIsADefect(String address) {
    assertThatIllegalArgumentException().isThrownBy(() -> throttle.reserveLogin(ANNA, address));
  }

  // An octet above 255 is no literal, and the JDK would look the whole string up as a name; the
  // refusal comes before any lookup, so it has no cause.
  @ParameterizedTest
  @ValueSource(strings = {"999.1.1.1", "256.0.0.1", "1.2.3.300"})
  void anOctetAbove255IsRefusedWithoutALookup(String address) {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> throttle.reserveLogin(ANNA, address))
        .withNoCause();
  }

  @Test
  void addressesInAnotherSlash64AreOtherKeys() {
    reserve(5, ANNA, "2001:db8:1:2::1");

    assertThatNoException().isThrownBy(() -> throttle.reserveLogin(ANNA, "2001:db8:1:3::1"));
  }

  @Test
  void twentyParallelAttemptsMakeNoMoreThanFiveReservations() throws Exception {
    int threads = 20;
    CyclicBarrier start = new CyclicBarrier(threads);
    List<Future<Boolean>> outcomes = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
      for (int i = 0; i < threads; i++) {
        outcomes.add(
            pool.submit(() -> {
              start.await();
              try {
                throttle.reserveLogin(ANNA, ADDRESS);
                return true;
              } catch (TooManyAttemptsException refused) {
                return false;
              }
            }));
      }
    }

    long reserved = 0;
    for (Future<Boolean> outcome : outcomes) {
      reserved += outcome.get() ? 1 : 0;
    }
    assertThat(reserved).isEqualTo(5);
  }

  // A full store first forgets the keys whose attempts have all left the window, then the key
  // reserved longest ago, and never grows.
  @Test
  void pastItsLimitTheStoreForgetsExpiredKeysFirstThenTheOldest() {
    AttemptThrottle small = throttle(1, 50, 3);
    Username boris = new Username("boris");
    Username clara = new Username("clara");
    small.reserveLogin(ANNA, ADDRESS);
    clock.advance(WINDOW);

    small.reserveLogin(boris, "192.0.2.2");
    assertThat(small.size()).as("the expired keys made room").isEqualTo(2);
    small.reserveLogin(clara, "192.0.2.3");
    assertThat(small.size()).as("boris's pair, the oldest live key, made room").isEqualTo(3);

    assertThat(refusal(small, clara, "192.0.2.3")).isNotNull();
    assertThatNoException().isThrownBy(() -> small.reserveLogin(boris, "192.0.2.2"));
    for (int i = 0; i < 20; i++) {
      small.reserveLogin(new Username("user" + i), "198.51.100." + i);
      assertThat(small.size()).isLessThanOrEqualTo(3);
    }
  }

  // A refusal moves its key to the end without a new instant, so an expired key may sit behind
  // live ones; a full store still forgets it before any live key.
  @Test
  void anExpiredKeyBehindLiveOnesIsForgottenBeforeThem() {
    AttemptThrottle small = throttle(1, 50, 6);
    Username boris = new Username("boris");
    small.reserveLogin(ANNA, "192.0.2.1");
    clock.advance(Duration.ofMinutes(10));
    small.reserveLogin(boris, "192.0.2.2");
    clock.advance(Duration.ofMinutes(1));
    assertThat(refusal(small, ANNA, "192.0.2.1")).isNotNull();
    clock.advance(Duration.ofMinutes(5));

    small.reserveLogin(new Username("clara"), "192.0.2.3");
    small.reserveLogin(new Username("dave"), "192.0.2.4");

    assertThat(refusal(small, boris, "192.0.2.2")).isNotNull();
  }

  @Test
  void aRefusalNamesTheKeyThatRefused() {
    reserve(5, ANNA, ADDRESS);
    assertThat(refusal(ANNA, ADDRESS).reason()).isEqualTo("pair");

    for (int i = 0; i < 45; i++) {
      throttle.reserveLogin(new Username("user" + i), ADDRESS);
    }
    assertThat(refusal(new Username("boris"), ADDRESS).reason()).isEqualTo("address");
  }

  // A fault of the service checked no password, so its attempt is no failure.
  @Test
  void aReleasedAttemptCountsForNeitherKey() {
    AttemptThrottle small = throttle(1, 1, 10_000);
    AttemptThrottle.LoginAttempt faulted = small.reserveLogin(ANNA, ADDRESS);

    small.release(faulted);

    assertThatNoException().isThrownBy(() -> small.reserveLogin(new Username("boris"), ADDRESS));
  }

  // Every attempt stays counted, a success included, since a success ends the token that made it.
  @Test
  void theSixthPasswordChangeOfAUserFromAnAddressIsRefused() {
    changePassword(5, ANNAS_ID, ADDRESS);

    TooManyAttemptsException refused = passwordRefusal(ANNAS_ID, ADDRESS);

    assertThat(refused.getStatusCode().value()).isEqualTo(429);
    assertThat(refused.getHeaders().getFirst("Retry-After")).isEqualTo("900");
    assertThatNoException().isThrownBy(() -> throttle.reservePasswordChange(ANNAS_ID, "192.0.2.2"));
    assertThatNoException()
        .isThrownBy(() -> throttle.reservePasswordChange(new UserId(UUID.randomUUID()), ADDRESS));
  }

  @Test
  void twoAddressesOfOneSlash64ShareAPasswordChangeBudget() {
    changePassword(5, ANNAS_ID, "2001:db8:1:2::1");

    assertThat(passwordRefusal(ANNAS_ID, "2001:db8:1:2:ffff::9")).isNotNull();
  }

  // A thief who guesses logins from an address leaves the owner's password change alone, and back.
  @Test
  void loginsAndPasswordChangesCountApart() {
    changePassword(5, ANNAS_ID, ADDRESS);
    assertThatNoException().isThrownBy(() -> reserve(5, ANNA, ADDRESS));
    assertThat(passwordRefusal(ANNAS_ID, ADDRESS)).isNotNull();
  }

  @Test
  void aRefusedPasswordChangeIsAudited(CapturedOutput output) {
    changePassword(5, ANNAS_ID, ADDRESS);
    assertThat(output.getOut()).doesNotContain("A password change was throttled");

    passwordRefusal(ANNAS_ID, ADDRESS);

    assertThat(output.getOut()).contains("A password change was throttled");
  }

  private void changePassword(int attempts, UserId user, String address) {
    for (int i = 0; i < attempts; i++) {
      throttle.reservePasswordChange(user, address);
    }
  }

  private TooManyAttemptsException passwordRefusal(UserId user, String address) {
    TooManyAttemptsException refused =
        catchThrowableOfType(
            TooManyAttemptsException.class, () -> throttle.reservePasswordChange(user, address));
    assertThat(refused).as("a refusal").isNotNull();
    return refused;
  }

  private AttemptThrottle throttle(int pairLimit, int addressLimit, int maxEntries) {
    return new AttemptThrottle(
        new ThrottleSettings(pairLimit, addressLimit, WINDOW, maxEntries), clock);
  }

  private void reserve(int attempts, Username username, String address) {
    for (int i = 0; i < attempts; i++) {
      throttle.reserveLogin(username, address);
    }
  }

  private TooManyAttemptsException refusal(Username username, String address) {
    return refusal(throttle, username, address);
  }

  private static TooManyAttemptsException refusal(
      AttemptThrottle throttle, Username username, String address) {
    TooManyAttemptsException refused =
        catchThrowableOfType(
            TooManyAttemptsException.class, () -> throttle.reserveLogin(username, address));
    assertThat(refused).as("a refusal").isNotNull();
    return refused;
  }
}
