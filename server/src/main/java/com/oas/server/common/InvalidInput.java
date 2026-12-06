package com.oas.server.common;

/** An intentionally rejected request or domain input. */
public final class InvalidInput extends IllegalArgumentException {
  public InvalidInput(String message) {
    super(message);
  }

  public InvalidInput(String message, Throwable cause) {
    super(message, cause);
  }
}
