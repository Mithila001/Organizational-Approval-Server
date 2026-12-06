package com.oas.server.common;

/** An authorization decision that deliberately denies an operation. */
public final class ForbiddenOperation extends SecurityException {
  public ForbiddenOperation(String message) {
    super(message);
  }
}
