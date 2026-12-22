package com.oas.server.system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ScannerConnection;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AdministrativeScope;
import com.oas.server.security.EffectiveAuthority;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class SystemOverviewTest {
  @TempDir Path temporary;

  @Test
  @SuppressWarnings("unchecked")
  void reportsActualDeploymentUnknownMetricsEffectiveLimitsAndRedactsPrivateConfiguration()
      throws Exception {
    var jdbc = mock(JdbcTemplate.class);
    var source = mock(DataSource.class);
    when(source.getConnection()).thenThrow(new SQLException("private database url and password"));
    var accounts = mock(AccountAuthorityReader.class);
    UUID system = UUID.randomUUID();
    when(accounts.read(system)).thenReturn(authority(system, true, 4));
    var environment = new MockEnvironment();
    environment.setActiveProfiles("prod");
    var root = ManagedMediaResetTest.mediaRoot(temporary);
    var properties = ManagedMediaResetTest.properties(root);
    var scanner = mock(ScannerConnection.class);
    var meters = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
    io.micrometer.core.instrument.Timer.builder("oas.api.requests")
        .tag("status", "2xx")
        .register(meters)
        .record(java.time.Duration.ofMillis(20));
    io.micrometer.core.instrument.Timer.builder("oas.api.requests")
        .tag("status", "4xx")
        .register(meters)
        .record(java.time.Duration.ofMillis(40));
    var overview =
        new SystemOverviewService(
            jdbc,
            source,
            mock(AuthorizationGuard.class),
            accounts,
            properties,
            scanner,
            environment,
            meters);
    when(jdbc.queryForObject(anyString(), any(RowMapper.class)))
        .thenReturn(
            new SystemOverviewService.Runtime(
                "prod",
                SystemOverviewService.Metric.unavailable("BUILD_VERSION_UNAVAILABLE"),
                Instant.EPOCH,
                "ACTIVE",
                "Demo label in production",
                true));
    var result = overview.overview(system, 4);
    assertEquals("prod", overview.runtimeEnvironment());
    assertTrue(result.runtime().demoDesignation());
    assertEquals("UNAVAILABLE", result.counts().status());
    assertNull(result.counts().value());
    assertNull(result.storage().databaseBytes().value());
    assertEquals("DISABLED", result.readiness().scanner());
    assertEquals(1024, result.limits().imageBytes());
    assertEquals(600, result.limits().accessTokenSeconds());
    assertEquals("BACKUP_STATUS_UNAVAILABLE", result.lastBackupAt().reason());
    assertEquals(2, result.activity().requests());
    assertEquals(1, result.activity().successful());
    assertEquals(1, result.activity().clientErrors());
    assertEquals(0, result.activity().serverErrors());
    assertEquals(30.0, result.activity().averageMillis().value());
    assertEquals("UNAVAILABLE", result.activity().warnings().status());
    var status = temporary.resolve("backup.json");
    java.nio.file.Files.writeString(
        status,
        """
        {"environment":"prod","state":"SUCCESS","lastSuccess":"2026-01-01T00:00:00Z",
        "lastAutomatic":"2026-01-01T00:00:00Z","updatedAt":"2026-01-01T00:00:00Z"}
        """);
    environment.setProperty("OAS_BACKUP_STATUS_FILE", status.toString());
    var backedUp = overview.overview(system, 4);
    assertEquals(Instant.parse("2026-01-01T00:00:00Z"), backedUp.lastBackupAt().value());
    assertEquals("SUCCESS", backedUp.backup().state());
    assertEquals("SCHEDULE_UNKNOWN", backedUp.backup().overdue().reason());
    String json = new JsonMapper().writeValueAsString(result);
    assertFalse(json.contains(root.toString()));
    assertFalse(json.contains("private database"));
    assertFalse(json.contains("password"));
    overview.overview(system, 4);
    verify(source, times(1)).getConnection();
    verify(accounts, times(3)).read(system);
    assertThrows(SecurityException.class, () -> overview.overview(system, 3));
    when(accounts.read(system)).thenReturn(authority(system, false, 4));
    assertThrows(SecurityException.class, () -> overview.overview(system, 4));
  }

  private static EffectiveAuthority authority(UUID id, boolean system, int credential) {
    return new EffectiveAuthority(
        id,
        system
            ? EffectiveAuthority.PrincipalKind.SUPER_USER
            : EffectiveAuthority.PrincipalKind.ORDINARY,
        null,
        null,
        "ACTIVE",
        true,
        true,
        true,
        credential,
        false,
        Set.of(),
        Set.of(),
        Set.of(),
        Set.of(),
        new AdministrativeScope(
            AdministrativeScope.UnitMode.OWN_UNIT,
            Set.of(),
            AdministrativeScope.WorkflowMode.SELECTED_WORKFLOWS,
            Set.of()));
  }
}
