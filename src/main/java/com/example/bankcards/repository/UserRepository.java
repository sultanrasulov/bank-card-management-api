package com.example.bankcards.repository;

import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

public interface UserRepository
    extends JpaRepository<User, UserId>, JpaSpecificationExecutor<User> {

  /**
   * The user as the owner of an aggregate it creates: its version grows at commit even though none
   * of its fields changes, so a concurrent change to it meets a stale version.
   */
  @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
  Optional<User> findAsOwnerById(UserId id);

  /**
   * The user with the name, read at login in one statement. A query method declared here runs in no
   * transaction of its own, unlike the methods Spring Data inherits.
   */
  Optional<User> findByUsername(Username username);

  /** Whether a user has the name; a registration checks it before the unique index has to. */
  boolean existsByUsername(Username username);
}
