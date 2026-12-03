package com.example.bankcards.entity;

import static com.example.bankcards.Builders.NOW;
import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R22")
class UserTest {

  private static final UserId ID =
      new UserId(UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2e"));
  private static final PasswordHash HASH =
      new PasswordHash("{bcrypt}$2a$12$abcdefghijklmnopqrstuv");
  private static final PasswordHash NEW_HASH =
      new PasswordHash("{bcrypt}$2a$12$zyxwvutsrqponmlkjihgfe");
  private static final Instant LATER = NOW.plusSeconds(60);

  @Test
  void registeringSetsBothMomentsFromOneNowAndStartsActive() {
    User user = User.register(ID, new Username("Alice"), HASH, Role.USER, NOW);

    assertThat(user.id()).isEqualTo(ID);
    assertThat(user.username()).isEqualTo(new Username("alice"));
    assertThat(user.passwordHash()).isEqualTo(HASH);
    assertThat(user.role()).isEqualTo(Role.USER);
    assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
    assertThat(user.registeredAt()).isEqualTo(new RegisteredAt(NOW));
    assertThat(user.passwordChangedAt()).isEqualTo(new PasswordChangedAt(NOW));
    // No version until the first save: Spring Data reads it to tell a new user from a stored one.
    assertThat(user.version()).isNull();
  }

  @Test
  @Tag("R1")
  void aCustomerIsIssuedACardHeldByThem() {
    User customer = aUser().build();

    Card card = aCard(customer).build();

    assertThat(card.cardholderId()).isEqualTo(customer.id());
    assertThat(card.isHeldBy(customer.id())).isTrue();
  }

  @Test
  void anAdminIsIssuedNoCard() {
    User admin = aUser().role(Role.ADMIN).build();

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> aCard(admin).build())
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.CARDHOLDER_NOT_CUSTOMER);
  }

  @Test
  void anAdminIsIssuedNoCardEvenWhenSuspended() {
    User admin = aUser().role(Role.ADMIN).build();
    admin.suspend();

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> aCard(admin).build())
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.CARDHOLDER_NOT_CUSTOMER);
  }

  @Test
  void aSuspendedUserIsIssuedNoCard() {
    User customer = aUser().build();
    customer.suspend();

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> aCard(customer).build())
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.CARDHOLDER_NOT_ACTIVE);
  }

  @Test
  void changingToTheRoleTheUserHasChangesNothing() {
    User user = aUser().build();
    List<Object> before = stateOf(user);

    user.changeRole(Role.USER);

    assertThat(stateOf(user)).isEqualTo(before);
  }

  @Test
  void changingTheRoleSetsOnlyTheRole() {
    User user = aUser().build();
    List<Object> before = stateOf(user);

    user.changeRole(Role.ADMIN);

    assertThat(user.role()).isEqualTo(Role.ADMIN);
    assertThat(stateOf(user)).isEqualTo(with(before, ROLE, Role.ADMIN));
  }

  @Test
  void changingThePasswordSetsTheHashAndItsMomentToExactlyNowAndNothingElse() {
    User user = aUser().build();
    List<Object> before = stateOf(user);

    user.changePassword(NEW_HASH, LATER);

    assertThat(stateOf(user))
        .isEqualTo(
            with(
                with(before, PASSWORD_HASH, NEW_HASH),
                PASSWORD_CHANGED_AT,
                new PasswordChangedAt(LATER)));
  }

  @Test
  void aPasswordChangedAtTheMomentOfRegistrationIsAccepted() {
    User user = aUser().build();

    user.changePassword(NEW_HASH, NOW);

    assertThat(user.passwordChangedAt()).isEqualTo(new PasswordChangedAt(NOW));
  }

  @Test
  void aPasswordChangedBeforeRegistrationIsADefect() {
    User user = aUser().build();
    List<Object> before = stateOf(user);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> user.changePassword(NEW_HASH, NOW.minusNanos(1_000)));
    assertThat(stateOf(user)).isEqualTo(before);
  }

  // The last change is where tokens stop being accepted; a clock that steps back must not move it.
  @Test
  void aPasswordChangedBeforeItsLastChangeIsADefect() {
    User user = aUser().build();
    user.changePassword(NEW_HASH, LATER);
    List<Object> before = stateOf(user);

    assertThatIllegalArgumentException()
        .isThrownBy(() -> user.changePassword(HASH, LATER.minusNanos(1_000)));
    assertThat(stateOf(user)).isEqualTo(before);
  }

  @Test
  void suspendingAnActiveUserSetsOnlyTheStatus() {
    User user = aUser().build();
    List<Object> before = stateOf(user);

    user.suspend();

    assertThat(user.status()).isEqualTo(UserStatus.SUSPENDED);
    assertThat(stateOf(user)).isEqualTo(with(before, STATUS, UserStatus.SUSPENDED));
  }

  @Test
  void reactivatingASuspendedUserMakesThemActiveAgain() {
    User user = aUser().build();
    user.suspend();

    user.reactivate();

    assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
  }

  @Test
  void suspendingASuspendedUserIsRefused() {
    User user = aUser().build();
    user.suspend();

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(user::suspend)
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.INVALID_USER_STATUS_TRANSITION);
    assertThat(user.status()).isEqualTo(UserStatus.SUSPENDED);
  }

  @Test
  void reactivatingAnActiveUserIsRefused() {
    User user = aUser().build();

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(user::reactivate)
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.INVALID_USER_STATUS_TRANSITION);
    assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
  }

  private static final int PASSWORD_HASH = 2;
  private static final int ROLE = 3;
  private static final int STATUS = 4;
  private static final int PASSWORD_CHANGED_AT = 6;

  // Every field of the user, so a test sees a change to any of them.
  private static List<Object> stateOf(User user) {
    return List.of(
        user.id(),
        user.username(),
        user.passwordHash(),
        user.role(),
        user.status(),
        user.registeredAt(),
        user.passwordChangedAt());
  }

  private static List<Object> with(List<Object> state, int field, Object value) {
    List<Object> changed = new ArrayList<>(state);
    changed.set(field, value);
    return changed;
  }
}
