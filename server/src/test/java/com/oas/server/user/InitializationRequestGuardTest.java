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
  void demoRejectsUnknownScenarioBeforeDatabaseAccess() {
    var environment =
        new MockEnvironment()
            .withProperty("OAS_ONESHOT", "populate")
            .withProperty("OAS_POPULATION_SCENARIO", "Organization");
    environment.setActiveProfiles("demo");
    var jdbc = mock(JdbcTemplate.class);
    var guard = new InitializationRequestGuard(environment, jdbc);

    assertThrows(IllegalStateException.class, () -> guard.run(new DefaultApplicationArguments()));
    verifyNoInteractions(jdbc);
  }

  @Test
  void productionRejectsPopulationBeforeDatabaseAccess() {
    var environment =
        new MockEnvironment()
            .withProperty("OAS_ONESHOT", "populate")
            .withProperty("OAS_POPULATION_SCENARIO", InitializationRequestGuard.FULL);
    environment.setActiveProfiles("prod");
    var jdbc = mock(JdbcTemplate.class);
    var guard = new InitializationRequestGuard(environment, jdbc);

    assertThrows(IllegalStateException.class, () -> guard.run(new DefaultApplicationArguments()));
    verifyNoInteractions(jdbc);
  }

  @Test
  void restoreValidationRefusesTheLiveDatabaseName() {
    var environment = new MockEnvironment().withProperty("OAS_MAINTENANCE_DB", "oas_demo");
    environment.setActiveProfiles("demo");
    assertThrows(
        IllegalStateException.class,
        () ->
            InitializationRequestGuard.stagingDatabase(
                environment, InitializationRequestGuard.runtimeRole(environment)));
  }
}
