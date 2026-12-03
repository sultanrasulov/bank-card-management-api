package com.example.bankcards.entity;

/** What a user is to the bank. Neither includes the other: an admin holds no card. */
public enum Role {
  /** A bank employee. */
  ADMIN,
  /** A customer, the only kind of user who holds cards. */
  USER
}
