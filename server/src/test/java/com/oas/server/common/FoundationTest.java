package com.oas.server.common;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

class FoundationTest {
  @Test
  void publicHealthWithholdsDependencyDetails() {
    var endpoint = mock(org.springframework.boot.health.actuate.endpoint.HealthEndpoint.class);
    var internal =
        mock(org.springframework.boot.health.actuate.endpoint.IndicatedHealthDescriptor.class);
    when(internal.getStatus()).thenReturn(org.springframework.boot.health.contributor.Status.DOWN);
    when(internal.getDetails()).thenReturn(java.util.Map.of("database", "internal value"));
    when(endpoint.health()).thenReturn(internal);
    var response = new HealthController(endpoint).health();
    assertEquals(503, response.getStatusCode().value());
    assertEquals(new HealthController.HealthStatus("DOWN"), response.getBody());
    assertEquals("no-store", response.getHeaders().getCacheControl());
  }

  @Test
  void disabledScannerIsNeverReady() {
    var config =
        new FoundationProperties(
            new FoundationProperties.Scanner(
                false, "127.0.0.1", 3310, Duration.ofSeconds(2), Duration.ofSeconds(20)),
            null,
            null,
            null,
            null);
    assertFalse(new ScannerConnection(config).ready());
  }

  @Test
  void authorizationGuardRequiresTransaction() {
    var guard = new AuthorizationGuard(mock(JdbcTemplate.class));
    assertThrows(IllegalStateException.class, () -> guard.acquire(false));
  }

  @Test
  void enabledJwtRequiresKeysAndClaims() {
    var jwt =
        new FoundationProperties.Jwt(
            true,
            "",
            "",
            null,
            null,
            Duration.ofMinutes(10),
            Duration.ofDays(7),
            Duration.ofDays(30));
    assertFalse(jwt.isValid());
  }

  @Test
  void devHealthUsesDatabaseAndStorageWithoutScanner(@TempDir Path root) throws Exception {
    var config =
        new FoundationProperties(
            new FoundationProperties.Scanner(
                false, "127.0.0.1", 3310, Duration.ofSeconds(2), Duration.ofSeconds(20)),
            new FoundationProperties.Storage(root, 1),
            null,
            null,
            List.of());
    var db = mock(DataSource.class);
    var connection = mock(Connection.class);
    var statement = mock(java.sql.Statement.class);
    var result = mock(java.sql.ResultSet.class);
    when(db.getConnection()).thenReturn(connection);
    when(connection.isValid(2)).thenReturn(true);
    when(connection.createStatement()).thenReturn(statement);
    when(statement.executeQuery(anyString())).thenReturn(result);
    when(result.next()).thenReturn(true);
    when(result.getBoolean(1)).thenReturn(true);
    var environment = new MockEnvironment();
    environment.setActiveProfiles("dev");
    var health = new FoundationHealth(db, environment, config, new ScannerConnection(config));
    assertEquals("UP", health.health().getStatus().getCode());
    environment.setActiveProfiles("demo");
    environment.setProperty("OAS_LOG_ROOT", root.resolve("logs").toString());
    assertEquals(
        "UP",
        new FoundationHealth(db, environment, config, new ScannerConnection(config))
            .health()
            .getStatus()
            .getCode());
    environment.setActiveProfiles("prod");
    assertEquals(
        "UP",
        new FoundationHealth(db, environment, config, new ScannerConnection(config))
            .health()
            .getStatus()
            .getCode());
    environment.setActiveProfiles("dev", "prod");
    assertThrows(
        IllegalStateException.class,
        () -> new FoundationHealth(db, environment, config, new ScannerConnection(config)));
    environment.setActiveProfiles("dev", "demo");
    assertThrows(
        IllegalStateException.class,
        () -> new FoundationHealth(db, environment, config, new ScannerConnection(config)));
    when(result.getBoolean(1)).thenReturn(false);
    assertEquals("DOWN", health.health().getStatus().getCode());
    when(result.getBoolean(1)).thenReturn(true);
    when(connection.isValid(2)).thenReturn(false);
    assertEquals("DOWN", health.health().getStatus().getCode());
  }
}
