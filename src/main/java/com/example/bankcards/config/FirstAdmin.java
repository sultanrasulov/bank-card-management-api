package com.example.bankcards.config;

import com.example.bankcards.entity.Password;
import com.example.bankcards.entity.Username;
import com.example.bankcards.service.UserService;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Registers the first admin from the settings when no user has the name, so the credentials live in
 * the environment, never in the repository or a migration. It runs once every bean is ready, the
 * schema migrated, and before the web server takes its first request.
 */
public final class FirstAdmin implements SmartInitializingSingleton {

  private final UserService users;
  private final BankProperties.Admin admin;

  FirstAdmin(UserService users, BankProperties.Admin admin) {
    this.users = users;
    this.admin = admin;
  }

  @Override
  public void afterSingletonsInstantiated() {
    users.registerFirstAdmin(
        new Username(admin.username()), new Password(admin.password().value()));
  }
}
