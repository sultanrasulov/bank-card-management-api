package com.example.bankcards.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;

import com.example.bankcards.Builders;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.Username;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Login answers an unknown username, a wrong password and a suspended user alike, and spends the
 * same work on each: one password check, against a dummy hash when no user has the name.
 */
@Tag("R4")
class LoginTest {

  private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");
  private static final Password RIGHT = new Password("the-right-password-of-a-user");
  private static final Password WRONG = new Password("a-wrong-password-of-a-user");
  private static final byte[] KEY = new byte[32];
  private static final String ADDRESS = "192.0.2.1";

  static {
    Arrays.fill(KEY, (byte) 5);
  }

  private final CountingEncoder encoder = new CountingEncoder();
  private final Map<Username, User> users = new ConcurrentHashMap<>();
  private final AttemptThrottle throttle =
      new AttemptThrottle(
          new ThrottleSettings(5, 50, Duration.ofMinutes(15), 10_000),
          Clock.fixed(NOW, ZoneOffset.UTC));
  private final Login login =
      new Login(
          username -> Optional.ofNullable(users.get(username)),
          encoder,
          throttle,
          new TokenIssuer(
              TokenCodecs.encoder(KEY),
              new TokenSettings(Duration.ofMinutes(30)),
              new PasswordFingerprint(KEY)),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void theRightPasswordGivesATokenForItsUser() {
    User user = stored(Builders.aUser().username("anna").password(RIGHT, encoder).build());

    AccessToken token = login.logIn(new Username("Anna"), RIGHT, ADDRESS);

    Jwt jwt = TokenCodecs.decoder(KEY, Clock.fixed(NOW, ZoneOffset.UTC)).decode(token.value());
    assertThat(jwt.getSubject()).isEqualTo(user.id().value().toString());
    assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
    assertThat(encoder.checked).containsExactly(user.passwordHash().value());
  }

  @Test
  void anUnknownUsernameIsCheckedOnceAgainstTheDummyHash() {
    Throwable failure = catchThrowable(() -> login.logIn(new Username("nobody"), RIGHT, ADDRESS));

    assertThat(failure).isInstanceOf(BadCredentialsException.class);
    assertThat(encoder.encoded).hasSize(1);
    assertThat(encoder.checked).containsExactlyElementsOf(encoder.encoded);
  }

  @Test
  void aWrongPasswordIsCheckedOnce() {
    User user = stored(Builders.aUser().password(RIGHT, encoder).build());

    Throwable failure = catchThrowable(() -> login.logIn(user.username(), WRONG, ADDRESS));

    assertThat(failure).isInstanceOf(BadCredentialsException.class);
    assertThat(encoder.checked).containsExactly(user.passwordHash().value());
  }

  // The status is read only after the password, so a suspension costs the same work and is told
  // apart by no one who lacks the password.
  @Test
  void aSuspendedUserIsRefusedAfterOnePasswordCheck() {
    User user = Builders.aUser().password(RIGHT, encoder).build();
    user.suspend();
    stored(user);

    Throwable failure = catchThrowable(() -> login.logIn(user.username(), RIGHT, ADDRESS));

    assertThat(failure).isInstanceOf(BadCredentialsException.class);
    assertThat(encoder.checked).containsExactly(user.passwordHash().value());
  }

  @Test
  void theThreeRefusalsAreOneAnswer() {
    User known = stored(Builders.aUser().password(RIGHT, encoder).build());
    User suspended = Builders.aUser().password(RIGHT, encoder).build();
    suspended.suspend();
    stored(suspended);

    List<Throwable> failures =
        List.of(
            catchThrowable(() -> login.logIn(new Username("nobody"), RIGHT, ADDRESS)),
            catchThrowable(() -> login.logIn(known.username(), WRONG, ADDRESS)),
            catchThrowable(() -> login.logIn(suspended.username(), RIGHT, ADDRESS)));

    Throwable first = failures.getFirst();
    assertThat(failures)
        .extracting(Throwable::getClass, Throwable::getMessage)
        .containsOnly(tuple(first.getClass(), first.getMessage()));
  }

  // A database that cannot answer is a fault of the service, never a wrong password.
  @Test
  void aFailedReadIsNoRefusal() {
    DataAccessResourceFailureException down = new DataAccessResourceFailureException("down");
    Login failing =
        new Login(
            username -> {
              throw down;
            },
            encoder,
            throttle,
            new TokenIssuer(
                TokenCodecs.encoder(KEY),
                new TokenSettings(Duration.ofMinutes(30)),
                new PasswordFingerprint(KEY)),
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatExceptionOfType(DataAccessResourceFailureException.class)
        .isThrownBy(() -> failing.logIn(new Username("anna"), RIGHT, ADDRESS))
        .isSameAs(down);
  }

  // The throttle refuses before the password, so a refused attempt costs no hash.
  @Test
  void theSixthFailureOfAPairIsRefusedWithoutAPasswordCheck() {
    User user = stored(Builders.aUser().password(RIGHT, encoder).build());
    for (int i = 0; i < 5; i++) {
      assertThat(catchThrowable(() -> login.logIn(user.username(), WRONG, ADDRESS)))
          .isInstanceOf(BadCredentialsException.class);
    }

    assertThatExceptionOfType(TooManyAttemptsException.class)
        .isThrownBy(() -> login.logIn(user.username(), RIGHT, ADDRESS));
    assertThat(encoder.checked).hasSize(5);
  }

  @Test
  void aSuccessResetsThePair() {
    User user = stored(Builders.aUser().password(RIGHT, encoder).build());
    for (int i = 0; i < 4; i++) {
      assertThat(catchThrowable(() -> login.logIn(user.username(), WRONG, ADDRESS)))
          .isInstanceOf(BadCredentialsException.class);
    }
    login.logIn(user.username(), RIGHT, ADDRESS);

    for (int i = 0; i < 5; i++) {
      assertThat(catchThrowable(() -> login.logIn(user.username(), WRONG, ADDRESS)))
          .isInstanceOf(BadCredentialsException.class);
    }
  }

  @Test
  void twentyParallelWrongAttemptsCheckNoMoreThanFivePasswords() throws Exception {
    User user = stored(Builders.aUser().password(RIGHT, encoder).build());
    int before = encoder.checked.size();
    int threads = 20;
    CyclicBarrier start = new CyclicBarrier(threads);
    List<Future<Throwable>> outcomes = new ArrayList<>();
    try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
      for (int i = 0; i < threads; i++) {
        outcomes.add(
            pool.submit(() -> {
              start.await();
              return catchThrowable(() -> login.logIn(user.username(), WRONG, ADDRESS));
            }));
      }
    }

    List<Throwable> failures = new ArrayList<>();
    for (Future<Throwable> outcome : outcomes) {
      failures.add(outcome.get());
    }
    assertThat(failures).filteredOn(BadCredentialsException.class::isInstance).hasSize(5);
    assertThat(failures).filteredOn(TooManyAttemptsException.class::isInstance).hasSize(15);
    assertThat(encoder.checked).hasSize(before + 5);
  }

  // A fault checked no password: a user who retries through an outage is not refused after it.
  @Test
  void aFaultOfTheServiceSpendsNoAttempt() {
    User user = Builders.aUser().password(RIGHT, encoder).build();
    AtomicInteger faults = new AtomicInteger(5);
    Login flaky =
        new Login(
            username -> {
              if (faults.getAndDecrement() > 0) {
                throw new DataAccessResourceFailureException("down");
              }
              return Optional.of(user);
            },
            encoder,
            throttle,
            new TokenIssuer(
                TokenCodecs.encoder(KEY),
                new TokenSettings(Duration.ofMinutes(30)),
                new PasswordFingerprint(KEY)),
            Clock.fixed(NOW, ZoneOffset.UTC));
    for (int i = 0; i < 5; i++) {
      assertThat(catchThrowable(() -> flaky.logIn(user.username(), RIGHT, ADDRESS)))
          .isInstanceOf(DataAccessResourceFailureException.class);
    }

    assertThat(flaky.logIn(user.username(), RIGHT, ADDRESS).value()).isNotBlank();
  }

  private User stored(User user) {
    users.put(user.username(), user);
    return user;
  }

  /** The test cost of BCrypt, recording each hash it writes and each hash it checks against. */
  private static final class CountingEncoder implements PasswordEncoder {

    private final PasswordEncoder delegate = PasswordEncoders.bcrypt(4);
    // Parallel logins write to them.
    private final List<String> encoded = Collections.synchronizedList(new ArrayList<>());
    private final List<String> checked = Collections.synchronizedList(new ArrayList<>());

    @Override
    public @Nullable String encode(@Nullable CharSequence rawPassword) {
      String hash = delegate.encode(rawPassword);
      if (hash != null) {
        encoded.add(hash);
      }
      return hash;
    }

    @Override
    public boolean matches(@Nullable CharSequence rawPassword, @Nullable String encodedPassword) {
      if (encodedPassword != null) {
        checked.add(encodedPassword);
      }
      return delegate.matches(rawPassword, encodedPassword);
    }
  }
}
