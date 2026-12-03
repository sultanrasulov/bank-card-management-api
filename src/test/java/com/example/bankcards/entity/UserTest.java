package com.example.bankcards.entity;

import static com.example.bankcards.Builders.NOW;
import static com.example.bankcards.Builders.aCard;
import static com.example.bankcards.Builders.aUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("R22")
class UserTest {

  private static final UserId ID =
      new UserId(UUID.fromString("0190a8f2-7c3e-7b1a-9d4e-2f6a8b0c1d2e"));
  private static final PasswordHash HASH =
      new PasswordHash("{bcrypt}$2a$12$abcdefghijklmnopqrstuv");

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
}
