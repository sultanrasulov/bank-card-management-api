package com.example.bankcards.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.Builders;
import com.example.bankcards.IntegrationTest;
import com.example.bankcards.MutableClock;
import com.example.bankcards.TestKeys;
import com.example.bankcards.entity.Role;
import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserStatus;
import com.example.bankcards.entity.Username;
import com.example.bankcards.repository.UserRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The service starts with one admin, whose credentials come from the environment only. */
@IntegrationTest
@Tag("R7")
class FirstAdminIT {

  private static final Username ADMIN = new Username(TestKeys.ADMIN_USERNAME);

  @Autowired private UserRepository users;
  @Autowired private PasswordEncoder encoder;
  @Autowired private FirstAdmin firstAdmin;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void aFreshStartHasOneActiveAdminWithThePasswordOfTheSettings() {
    assertThat(users.findAll())
        .singleElement()
        .satisfies(admin -> {
          assertThat(admin.username()).isEqualTo(ADMIN);
          assertThat(admin.role()).isEqualTo(Role.ADMIN);
          assertThat(admin.status()).isEqualTo(UserStatus.ACTIVE);
          assertThat(admin.registeredAt().value()).isEqualTo(MutableClock.START);
          assertThat(admin.passwordHash().value()).startsWith("{bcrypt}");
          assertThat(
                  encoder.matches(TestKeys.adminPassword().value(), admin.passwordHash().value()))
              .isTrue();
        });
  }

  @Test
  void aSecondStartRegistersNoOtherAdmin() {
    firstAdmin.afterSingletonsInstantiated();

    assertThat(users.count()).isOne();
  }

  @Test
  void aUserOfThatNameIsLeftAsItIsWhateverItsRoleAndStatus() {
    jdbc.execute("truncate table users cascade");
    User customer = Builders.aUser().username(TestKeys.ADMIN_USERNAME).role(Role.USER).build();
    customer.suspend();
    users.save(customer);

    firstAdmin.afterSingletonsInstantiated();

    assertThat(users.findAll())
        .singleElement()
        .satisfies(user -> {
          assertThat(user.id()).isEqualTo(customer.id());
          assertThat(user.role()).isEqualTo(Role.USER);
          assertThat(user.status()).isEqualTo(UserStatus.SUSPENDED);
          assertThat(user.passwordHash()).isEqualTo(customer.passwordHash());
        });
  }
}
