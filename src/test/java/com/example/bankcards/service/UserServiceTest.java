package com.example.bankcards.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.example.bankcards.Builders;
import com.example.bankcards.entity.DomainCode;
import com.example.bankcards.entity.DomainException;
import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.CardRepository;
import com.example.bankcards.repository.UserRepository;
import com.example.bankcards.security.PasswordEncoders;
import com.example.bankcards.util.UuidV7Generator;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("R7")
@ExtendWith(OutputCaptureExtension.class)
class UserServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-05T10:15:30.123456Z");
  private static final Password PASSWORD = new Password("the-password-of-a-new-user");

  private final UserRepository users = mock(UserRepository.class);
  private final CardRepository cards = mock(CardRepository.class);
  private final PasswordEncoder encoder = PasswordEncoders.bcrypt(4);
  private final List<User> saved = new ArrayList<>();
  private final UserService service =
      new UserService(
          users,
          cards,
          encoder,
          new UuidV7Generator(new SecureRandom()),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void startATransaction() {
    TransactionSynchronizationManager.initSynchronization();
    given(users.save(any(User.class)))
        .willAnswer(invocation -> {
          User user = invocation.getArgument(0);
          saved.add(user);
          return user;
        });
  }

  @AfterEach
  void endTheTransaction() {
    TransactionSynchronizationManager.clearSynchronization();
  }

  @Test
  void aRegisteredUserIsActiveWithAHashOfThePasswordAndAnIdentifierOfNow() {
    User user = service.register(new Username("Anna"), PASSWORD, Role.USER);

    assertThat(saved).containsExactly(user);
    assertThat(user.username()).isEqualTo(new Username("anna"));
    assertThat(user.role()).isEqualTo(Role.USER);
    assertThat(user.status()).isEqualTo(UserStatus.ACTIVE);
    assertThat(user.registeredAt().value()).isEqualTo(NOW);
    assertThat(user.passwordHash().value()).startsWith("{bcrypt}");
    assertThat(encoder.matches(PASSWORD.value(), user.passwordHash().value())).isTrue();
    UUID id = user.id().value();
    assertThat(id.version()).isEqualTo(7);
    assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(NOW.toEpochMilli());
  }

  @Test
  void aTakenUsernameIsADuplicateAndNothingIsSaved() {
    given(users.existsByUsername(new Username("anna"))).willReturn(true);

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> service.register(new Username("anna"), PASSWORD, Role.USER))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.DUPLICATE_USERNAME);
    assertThat(saved).isEmpty();
    assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
  }

  // The event is written by the commit, so a registration that a rollback undoes records nothing.
  @Test
  void theRegistrationIsAuditedOnlyAfterTheCommit(CapturedOutput output) {
    service.register(new Username("anna"), PASSWORD, Role.USER);

    assertThat(output.getOut()).doesNotContain("Registered a user");
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(output.getOut()).contains("Registered a user");
  }

  @Test
  void aUserIsReadByIdentifier() {
    User user = Builders.aUser().build();
    given(users.findById(user.id())).willReturn(Optional.of(user));

    assertThat(service.user(user.id())).isSameAs(user);
  }

  @Test
  void anUnknownIdentifierIsNotFound() {
    UserId unknown = new UserId(UUID.randomUUID());
    given(users.findById(unknown)).willReturn(Optional.empty());

    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(() -> service.user(unknown))
        .extracting(DomainException::code)
        .isEqualTo(DomainCode.USER_NOT_FOUND);
  }

  @Test
  void aPageOfUsersIsReadWithEveryFilterGiven() {
    User anna = Builders.aUser().build();
    PageRequest pageable = PageRequest.of(0, 20);
    given(users.findAll(ArgumentMatchers.<Specification<User>>any(), eq(pageable)))
        .willReturn(new PageImpl<>(List.of(anna), pageable, 1));

    Page<User> page =
        service.users(Role.USER, UserStatus.ACTIVE, new Username.Prefix("an"), pageable);

    assertThat(page.getContent()).containsExactly(anna);
  }

  @Test
  void aPageOfUsersIsReadWithoutFilters() {
    PageRequest pageable = PageRequest.of(1, 5);
    given(users.findAll(ArgumentMatchers.<Specification<User>>any(), eq(pageable)))
        .willReturn(Page.empty(pageable));

    assertThat(service.users(null, null, null, pageable)).isEmpty();
  }

  @Test
  void aCustomerIsPromoted() {
    User anna = toChange(Builders.aUser().build());

    User changed = service.changeRole(callerId(), anna.id(), Role.ADMIN);

    assertThat(changed).isSameAs(anna);
    assertThat(anna.role()).isEqualTo(Role.ADMIN);
  }

  @Test
  void anActiveAdminIsDemotedWhileAnotherActiveAdminRemains() {
    User caller = Builders.aUser().role(Role.ADMIN).build();
    User bob = toChange(Builders.aUser().role(Role.ADMIN).build());
    given(users.lockActiveAdmins()).willReturn(List.of(caller, bob));

    service.changeRole(caller.id(), bob.id(), Role.USER);

    assertThat(bob.role()).isEqualTo(Role.USER);
  }

  // Setting a value the user has is a PUT that changes nothing: no rule applies, not even the rule
  // against changing oneself, and no lock is taken, which would otherwise find no other admin here.
  @Test
  void theRoleAUserHasIsSetWithoutAnyCheck() {
    User caller = toChange(Builders.aUser().role(Role.ADMIN).build());

    User unchanged = service.changeRole(caller.id(), caller.id(), Role.ADMIN);

    assertThat(unchanged.role()).isEqualTo(Role.ADMIN);
    assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
  }

  // The rule against changing oneself comes before the lock, which would find no other admin here.
  @Test
  void anAdminDoesNotDemoteThemselves() {
    User caller = toChange(Builders.aUser().role(Role.ADMIN).build());

    assertRefused(
        () -> service.changeRole(caller.id(), caller.id(), Role.USER),
        DomainCode.SELF_MODIFICATION);
    assertThat(caller.role()).isEqualTo(Role.ADMIN);
  }

  // The locked rows decide: the target loaded before the lock may already be out of date.
  @Test
  void theLastActiveAdminIsNotDemoted() {
    User bob = toChange(Builders.aUser().role(Role.ADMIN).build());
    given(users.lockActiveAdmins()).willReturn(List.of(bob));

    assertRefused(
        () -> service.changeRole(callerId(), bob.id(), Role.USER), DomainCode.LAST_ACTIVE_ADMIN);
    assertThat(bob.role()).isEqualTo(Role.ADMIN);
  }

  // A suspended admin takes nothing away from the active admins, so no lock is asked.
  @Test
  void aSuspendedAdminIsDemotedWithoutTheLastAdminCheck() {
    User bob = Builders.aUser().role(Role.ADMIN).build();
    bob.suspend();
    toChange(bob);

    service.changeRole(callerId(), bob.id(), Role.USER);

    assertThat(bob.role()).isEqualTo(Role.USER);
  }

  @Test
  void aCustomerWhoHoldsAnOpenCardIsNotPromoted() {
    User anna = toChange(Builders.aUser().build());
    given(cards.existsByCardholderIdAndClosedAtIsNull(anna.id())).willReturn(true);

    assertRefused(
        () -> service.changeRole(callerId(), anna.id(), Role.ADMIN), DomainCode.USER_HOLDS_CARDS);
    assertThat(anna.role()).isEqualTo(Role.USER);
  }

  @Test
  void anUnknownUserIsNotChanged() {
    UserId unknown = new UserId(UUID.randomUUID());

    assertRefused(
        () -> service.changeRole(callerId(), unknown, Role.ADMIN), DomainCode.USER_NOT_FOUND);
    assertRefused(
        () -> service.resetPassword(callerId(), unknown, PASSWORD), DomainCode.USER_NOT_FOUND);
    assertRefused(() -> service.suspend(callerId(), unknown), DomainCode.USER_NOT_FOUND);
    assertRefused(() -> service.reactivate(unknown), DomainCode.USER_NOT_FOUND);
  }

  @Test
  void aPasswordIsResetAtNow() {
    User anna = toChange(Builders.aUser().build());
    Password reset = new Password("the-password-an-admin-sets");

    service.resetPassword(callerId(), anna.id(), reset);

    assertThat(encoder.matches(reset.value(), anna.passwordHash().value())).isTrue();
    assertThat(anna.passwordChangedAt().value()).isEqualTo(NOW);
  }

  @Test
  void anAdminDoesNotResetTheirOwnPassword() {
    User caller = toChange(Builders.aUser().role(Role.ADMIN).build());
    String hash = caller.passwordHash().value();

    assertRefused(
        () -> service.resetPassword(caller.id(), caller.id(), PASSWORD),
        DomainCode.SELF_MODIFICATION);
    assertThat(caller.passwordHash().value()).isEqualTo(hash);
  }

  @Test
  void aCustomerIsSuspendedAndReactivated() {
    User anna = toChange(Builders.aUser().build());

    assertThat(service.suspend(callerId(), anna.id()).status()).isEqualTo(UserStatus.SUSPENDED);
    assertThat(service.reactivate(anna.id()).status()).isEqualTo(UserStatus.ACTIVE);
  }

  @Test
  void anActiveAdminIsSuspendedWhileAnotherActiveAdminRemains() {
    User caller = Builders.aUser().role(Role.ADMIN).build();
    User bob = toChange(Builders.aUser().role(Role.ADMIN).build());
    given(users.lockActiveAdmins()).willReturn(List.of(bob, caller));

    service.suspend(caller.id(), bob.id());

    assertThat(bob.status()).isEqualTo(UserStatus.SUSPENDED);
  }

  @Test
  void anAdminDoesNotSuspendThemselves() {
    User caller = toChange(Builders.aUser().role(Role.ADMIN).build());

    assertRefused(() -> service.suspend(caller.id(), caller.id()), DomainCode.SELF_MODIFICATION);
    assertThat(caller.status()).isEqualTo(UserStatus.ACTIVE);
  }

  @Test
  void theLastActiveAdminIsNotSuspended() {
    User bob = toChange(Builders.aUser().role(Role.ADMIN).build());
    given(users.lockActiveAdmins()).willReturn(List.of(bob));

    assertRefused(() -> service.suspend(callerId(), bob.id()), DomainCode.LAST_ACTIVE_ADMIN);
    assertThat(bob.status()).isEqualTo(UserStatus.ACTIVE);
  }

  // A suspended admin is no active admin to keep, so the user's own transition answers.
  @Test
  void aSuspendedAdminIsNotSuspendedAgain() {
    User bob = Builders.aUser().role(Role.ADMIN).build();
    bob.suspend();
    toChange(bob);

    assertRefused(
        () -> service.suspend(callerId(), bob.id()), DomainCode.INVALID_USER_STATUS_TRANSITION);
  }

  @Test
  void anActiveUserIsNotReactivated() {
    User anna = toChange(Builders.aUser().build());

    assertRefused(() -> service.reactivate(anna.id()), DomainCode.INVALID_USER_STATUS_TRANSITION);
  }

  @Test
  void everyChangeIsAuditedOnlyAfterTheCommit(CapturedOutput output) {
    User anna = toChange(Builders.aUser().build());
    given(users.lockActiveAdmins()).willReturn(List.of(Builders.aUser().role(Role.ADMIN).build()));

    service.changeRole(callerId(), anna.id(), Role.ADMIN);
    service.changeRole(callerId(), anna.id(), Role.USER);
    service.resetPassword(callerId(), anna.id(), PASSWORD);
    service.suspend(callerId(), anna.id());
    service.reactivate(anna.id());

    assertThat(output.getOut()).doesNotContain("a user");
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(output.getOut())
        .containsSubsequence(
            "Changed a user's role",
            "Changed a user's role",
            "Reset a user's password",
            "Suspended a user",
            "Reactivated a user");
  }

  @Test
  @Tag("R16")
  void theOwnPasswordChangesWhenTheCurrentOneIsRight(CapturedOutput output) {
    Password current = new Password("the-current-password-of-anna");
    Password next = new Password("the-next-password-of-anna");
    User anna = Builders.aUser().password(current, encoder).build();
    given(users.findById(anna.id())).willReturn(Optional.of(anna));

    service.changeOwnPassword(anna.id(), current, next);

    assertThat(encoder.matches(next.value(), anna.passwordHash().value())).isTrue();
    assertThat(anna.passwordChangedAt().value()).isEqualTo(NOW);
    assertThat(output.getOut()).doesNotContain("Changed their own password");
    TransactionSynchronizationManager.getSynchronizations()
        .forEach(TransactionSynchronization::afterCommit);
    assertThat(output.getOut()).contains("Changed their own password");
  }

  @Test
  void aWrongCurrentPasswordChangesNothing() {
    User anna = Builders.aUser().password(PASSWORD, encoder).build();
    String hash = anna.passwordHash().value();
    given(users.findById(anna.id())).willReturn(Optional.of(anna));

    assertRefused(
        () ->
            service.changeOwnPassword(
                anna.id(), new Password("not-the-password-of-anna"), new Password("x".repeat(15))),
        DomainCode.WRONG_CURRENT_PASSWORD);
    assertThat(anna.passwordHash().value()).isEqualTo(hash);
    assertThat(anna.passwordChangedAt().value()).isEqualTo(Builders.NOW);
    assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
  }

  @Test
  void theFirstAdminIsRegisteredWhenNoUserHasTheName() {
    service.registerFirstAdmin(new Username("admin"), PASSWORD);

    assertThat(saved)
        .singleElement()
        .satisfies(admin -> {
          assertThat(admin.username()).isEqualTo(new Username("admin"));
          assertThat(admin.role()).isEqualTo(Role.ADMIN);
          assertThat(admin.status()).isEqualTo(UserStatus.ACTIVE);
        });
  }

  // A user of that name, whatever its role or status, is left as it is.
  @Test
  void theFirstAdminIsNotRegisteredWhenAUserHasTheName() {
    given(users.existsByUsername(new Username("admin"))).willReturn(true);

    service.registerFirstAdmin(new Username("admin"), PASSWORD);

    assertThat(saved).isEmpty();
  }

  private User toChange(User user) {
    given(users.findToChangeById(user.id())).willReturn(Optional.of(user));
    return user;
  }

  // Another admin, who is never the user changed.
  private static UserId callerId() {
    return new UserId(UUID.randomUUID());
  }

  private static void assertRefused(Runnable change, DomainCode code) {
    assertThatExceptionOfType(DomainException.class)
        .isThrownBy(change::run)
        .extracting(DomainException::code)
        .isEqualTo(code);
  }
}
