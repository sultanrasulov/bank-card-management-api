package com.example.bankcards.repository;

import com.example.bankcards.entity.User;
import com.example.bankcards.entity.UserId;
import com.example.bankcards.entity.Username;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository
    extends JpaRepository<User, UserId>, JpaSpecificationExecutor<User> {

  /**
   * The user as the owner of an aggregate it creates: its version grows at commit even though none
   * of its fields changes, so a concurrent change to it meets a stale version.
   */
  @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
  Optional<User> findAsOwnerById(UserId id);

  /**
   * The user an admin is about to change. It is read apart from {@code findById}, which the token
   * check calls on every request, so a race test can hold a change right after this read.
   */
  Optional<User> findToChangeById(UserId id);

  /**
   * Locks the active admins' rows, ordered by identifier so two callers lock them in one order. A
   * row another transaction changed meanwhile is checked again once its lock is granted, so the
   * rows returned are the active admins as of the lock, while an admin loaded before it keeps the
   * fields it was read with.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.role = ADMIN and u.status = ACTIVE order by u.id")
  List<User> lockActiveAdmins();

  /**
   * The user with the name, read at login in one statement. A query method declared here runs in no
   * transaction of its own, unlike the methods Spring Data inherits.
   */
  Optional<User> findByUsername(Username username);

  /** Whether a user has the name; a registration checks it before the unique index has to. */
  boolean existsByUsername(Username username);
}
