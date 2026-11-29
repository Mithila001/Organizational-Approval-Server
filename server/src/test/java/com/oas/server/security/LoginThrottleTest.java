package com.oas.server.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LoginThrottleTest {
  @Test
  void blocksAfterTenFailuresAndClearsAfterSuccess() {
    var throttle = new LoginThrottle();
    for (int attempt = 0; attempt < 10; attempt++) throttle.failed("client:user");

    assertThrows(LoginThrottle.Throttled.class, () -> throttle.check("client:user"));
    throttle.succeeded("client:user");
    assertDoesNotThrow(() -> throttle.check("client:user"));
  }
}
