package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

class InitializationRequestGuardTest {
  @Test
  void demoRequiresExplicitFullBeforeDatabaseAccess() {
    var environment =
        new MockEnvironment()
            .withProperty("OAS_DEV_INIT_ENABLED", "true")
            .withProperty("OAS_DEV_ACTIVITY_MODE", "Organization")
            .withProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", "true");
    environment.setActiveProfiles("demo");
    var jdbc = mock(JdbcTemplate.class);
    var guard = new InitializationRequestGuard(environment, jdbc);

    assertThrows(
        IllegalStateException.class, () -> guard.run(new DefaultApplicationArguments()));
    verifyNoInteractions(jdbc);
  }

  @Test
  void productionRejectsAnExplicitInitializationBeforeDatabaseAccess() {
    var environment =
        new MockEnvironment()
            .withProperty("OAS_DEV_INIT_ENABLED", "true")
            .withProperty("OAS_DEV_ACTIVITY_MODE", "Full");
    environment.setActiveProfiles("prod");
    var jdbc = mock(JdbcTemplate.class);
    var guard = new InitializationRequestGuard(environment, jdbc);

    assertThrows(
        IllegalStateException.class, () -> guard.run(new DefaultApplicationArguments()));
    verifyNoInteractions(jdbc);
  }
}
