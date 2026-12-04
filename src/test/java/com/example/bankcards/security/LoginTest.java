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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

  static {
    Arrays.fill(KEY, (byte) 5);
  }

  private final CountingEncoder encoder = new CountingEncoder();
  private final Map<Username, User> users = new HashMap<>();
  private final Login login =
      new Login(
          username -> Optional.ofNullable(users.get(username)),
          encoder,
          new TokenIssuer(TokenCodecs.encoder(KEY), new TokenSettings(Duration.ofMinutes(30))),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void theRightPasswordGivesATokenForItsUser() {
    User user = stored(Builders.aUser().username("anna").password(RIGHT, encoder).build());

    AccessToken token = login.logIn(new Username("Anna"), RIGHT);

    Jwt jwt = TokenCodecs.decoder(KEY, Clock.fixed(NOW, ZoneOffset.UTC)).decode(token.value());
    assertThat(jwt.getSubject()).isEqualTo(user.id().value().toString());
    assertThat(jwt.getIssuedAt()).isEqualTo(NOW);
    assertThat(encoder.checked).containsExactly(user.passwordHash().value());
  }

  @Test
  void anUnknownUsernameIsCheckedOnceAgainstTheDummyHash() {
    Throwable failure = catchThrowable(() -> login.logIn(new Username("nobody"), RIGHT));

    assertThat(failure).isInstanceOf(BadCredentialsException.class);
    assertThat(encoder.encoded).hasSize(1);
    assertThat(encoder.checked).containsExactlyElementsOf(encoder.encoded);
  }

  @Test
  void aWrongPasswordIsCheckedOnce() {
    User user = stored(Builders.aUser().password(RIGHT, encoder).build());

    Throwable failure = catchThrowable(() -> login.logIn(user.username(), WRONG));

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

    Throwable failure = catchThrowable(() -> login.logIn(user.username(), RIGHT));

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
            catchThrowable(() -> login.logIn(new Username("nobody"), RIGHT)),
            catchThrowable(() -> login.logIn(known.username(), WRONG)),
            catchThrowable(() -> login.logIn(suspended.username(), RIGHT)));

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
            new TokenIssuer(TokenCodecs.encoder(KEY), new TokenSettings(Duration.ofMinutes(30))),
            Clock.fixed(NOW, ZoneOffset.UTC));

    assertThatExceptionOfType(DataAccessResourceFailureException.class)
        .isThrownBy(() -> failing.logIn(new Username("anna"), RIGHT))
        .isSameAs(down);
  }

  private User stored(User user) {
    users.put(user.username(), user);
    return user;
  }

  /** The test cost of BCrypt, recording each hash it writes and each hash it checks against. */
  private static final class CountingEncoder implements PasswordEncoder {

    private final PasswordEncoder delegate = PasswordEncoders.bcrypt(4);
    private final List<String> encoded = new ArrayList<>();
    private final List<String> checked = new ArrayList<>();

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
