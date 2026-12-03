package com.example.bankcards.entity;

import java.io.Serial;

/**
 * A rule of the domain refused an operation. Unchecked, so it rolls the use case's transaction
 * back. Built from its code alone: the message is the code, so it never quotes a value the client
 * sent, and it wraps nothing, since it starts in the domain.
 */
public final class DomainException extends RuntimeException {

  @Serial private static final long serialVersionUID = 1L;

  private final DomainCode code;

  public DomainException(DomainCode code) {
    super(code.code());
    this.code = code;
  }

  public DomainCode code() {
    return code;
  }
}
