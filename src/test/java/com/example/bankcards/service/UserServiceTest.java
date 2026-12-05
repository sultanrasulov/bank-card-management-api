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
  private final PasswordEncoder encoder = PasswordEncoders.bcrypt(4);
  private final List<User> saved = new ArrayList<>();
  private final UserService service =
      new UserService(
          users,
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
}
