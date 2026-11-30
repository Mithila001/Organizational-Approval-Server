package com.oas.server.system;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.FoundationProperties;
import com.oas.server.media.MediaFiles;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.LoginThrottle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class FactoryResetIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");
  private static final String PASSWORD = "Disposable-reset-test-only";
  private static final String HASH =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(PASSWORD);
  @TempDir Path temporary;
  private JdbcTemplate jdbc;
  private DataSourceTransactionManager manager;
  private AuthorizationGuard guard;
  private FoundationProperties properties;
  private MockEnvironment environment;
  private ManagedMediaReset media;
  private FactoryResetService service;
  private UUID system, ordinary;
  private Path root;

  @BeforeEach
  void disposableDatabaseAndManagedStorage() throws Exception {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    var flyway = Flyway.configure().dataSource(source).cleanDisabled(false).load();
    flyway.clean();
    flyway.migrate();
    jdbc = new JdbcTemplate(source);
    manager = new DataSourceTransactionManager(source);
    guard = new AuthorizationGuard(jdbc);
    root = ManagedMediaResetTest.mediaRoot(temporary);
    properties = ManagedMediaResetTest.properties(root);
    environment = new MockEnvironment();
    environment.setActiveProfiles("dev");
    media = new ManagedMediaReset(properties, environment);
    service = service(media);
    system = UUID.randomUUID();
    ordinary = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
        VALUES (?,'system','Protected operator',?,'ACTIVE',false,'SUPER_USER')
        """,
        system,
        HASH);
    UUID role = UUID.randomUUID(), unit = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'EMPLOYEE','Employee')", role);
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Office')", unit);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES (?,?,?,'employee','Employee',?,'ACTIVE',false)
        """,
        ordinary,
        role,
        unit,
        HASH);
    jdbc.update(
        "UPDATE organization_settings SET setup_state='ACTIVE',organization_name='Isolated reset office',version=3 WHERE id=1");
    UUID session = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO refresh_sessions(id,user_id,absolute_expires_at,credential_version) VALUES (?,?,now()+interval '1 day',0)",
        session,
        system);
    jdbc.update(
        "INSERT INTO refresh_tokens(id,session_id,token_hash,expires_at) VALUES (?,?,'fixture-refresh',now()+interval '1 hour')",
        UUID.randomUUID(),
        session);
    UUID workflow = UUID.randomUUID(),
        version = UUID.randomUUID(),
        letter = UUID.randomUUID(),
        revision = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO workflows(id,name,mode) VALUES (?,'Disposable graph','OPEN')", workflow);
    jdbc.update(
        "INSERT INTO workflow_versions(id,workflow_id,version_number,definition_format,lifecycle) VALUES (?,?,1,'DAG','PUBLISHED')",
        version,
        workflow);
    jdbc.update("UPDATE workflows SET current_version_id=? WHERE id=?", version, workflow);
    jdbc.update(
        "INSERT INTO letters(id,author_user_id,workflow_id,creation_kind) VALUES (?,?,?,'HUMAN_DRAFT')",
        letter,
        ordinary,
        workflow);
    jdbc.update(
        "INSERT INTO letter_revisions(id,letter_id,revision_number,title,body,created_by,actor_snapshot) VALUES (?,?,1,'private title','private body',?,'{}'::jsonb)",
        revision,
        letter,
        ordinary);
    jdbc.update("UPDATE letters SET current_revision_id=? WHERE id=?", revision, letter);
    jdbc.update(
        "INSERT INTO notifications(id,recipient_user_id,event_key,letter_id,context) VALUES (?,?,'test',?,'{}'::jsonb)",
        UUID.randomUUID(),
        ordinary,
        letter);
    UUID field = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO profile_field_definitions(id,field_key,label,value_type,lifecycle,published_at) VALUES (?,'extension','Extension','SHORT_TEXT','ACTIVE',now())",
        field);
    jdbc.update(
        "INSERT INTO user_profile_values(user_id,field_id,value,updated_by) VALUES (?,?,?::jsonb,?)",
        ordinary,
        field,
        "\"123\"",
        system);
    Files.writeString(root.resolve("ready/images/organization-image"), "fixture media");
  }

  @Test
  void successfulResetPreservesProtectedIdentityAndDeploymentInvalidatesSessionsAndCannotReplay()
      throws Exception {
    Path deployment =
        Files.writeString(temporary.resolve("deployment-key"), "unchanged deployment");
    var prepared = service.prepare(system, 0, "old-access-jti", PASSWORD, null);
    assertEquals("dev", prepared.environment());
    assertEquals("RESET Isolated reset office", prepared.confirmation());
    assertFalse(
        jdbc.queryForObject("SELECT token_hash FROM system_reset_authorizations", String.class)
            .equals(prepared.token()));
    var completed = confirm(service, prepared, 0, "old-access-jti", false);
    assertEquals("COMPLETED", completed.state());
    assertEquals("COMPLETE", completed.step());
    assertTrue(completed.requiresFreshLogin());
    assertEquals(
        "INITIALIZING",
        jdbc.queryForObject("SELECT setup_state FROM organization_settings", String.class));
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
    assertEquals(
        HASH,
        jdbc.queryForObject("SELECT password_hash FROM users WHERE id=?", String.class, system));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT credential_version FROM users WHERE id=?", Integer.class, system));
    for (String table :
        java.util.List.of(
            "refresh_sessions",
            "refresh_tokens",
            "roles",
            "organizational_units",
            "workflows",
            "letters",
            "letter_revisions",
            "notifications",
            "profile_field_definitions",
            "user_profile_values"))
      assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class), table);
    assertTrue(jdbc.queryForObject("SELECT count(*) FROM permissions", Integer.class) > 0);
    assertTrue(
        jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class) >= 7);
    assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM system_reset_events", Integer.class));
    assertEquals("unchanged deployment", Files.readString(deployment));
    assertFalse(Files.exists(root.resolve("ready/images/organization-image")));
    assertThrows(SecurityException.class, () -> service.status(system, 0));
    assertEquals(completed.operationId(), service.status(system, 1).operationId());
    assertEquals(
        "RESET_AUTHORIZATION_INVALID",
        assertThrows(
                ContractProblem.class,
                () ->
                    service.reset(
                        system,
                        1,
                        "new-access-jti",
                        prepared.token(),
                        prepared.confirmation(),
                        completed.organizationVersion(),
                        "Attempt replay",
                        false))
            .code());
  }

  @Test
  void requiresProtectedFreshCredentialsCorrectSessionConfirmationAndNonexpiredAuthorization() {
    assertThrows(
        SecurityException.class, () -> service.prepare(ordinary, 0, "ordinary", PASSWORD, null));
    assertThrows(
        SecurityException.class,
        () -> service.prepare(system, 0, "system", "incorrect-password", null));
    var prepared = service.prepare(system, 0, "session", PASSWORD, null);
    assertEquals(
        "RESET_AUTHORIZATION_INVALID",
        assertThrows(
                ContractProblem.class,
                () ->
                    service.reset(
                        system,
                        0,
                        "session",
                        prepared.token(),
                        "Wrong confirmation",
                        3,
                        "Reset fixture",
                        false))
            .code());
    assertEquals(
        "RESET_AUTHORIZATION_INVALID",
        assertThrows(
                ContractProblem.class,
                () ->
                    service.reset(
                        system,
                        0,
                        "different-session",
                        prepared.token(),
                        prepared.confirmation(),
                        3,
                        "Reset fixture",
                        false))
            .code());
    assertNull(
        jdbc.queryForObject(
            "SELECT consumed_at FROM system_reset_authorizations", java.sql.Timestamp.class));
    jdbc.update(
        "UPDATE system_reset_authorizations SET created_at=now()-interval '10 minutes',expires_at=now()-interval '1 minute'");
    assertEquals(
        "RESET_AUTHORIZATION_INVALID",
        assertThrows(ContractProblem.class, () -> confirm(service, prepared, 0, "session", false))
            .code());
    assertEquals(
        "ACTIVE",
        jdbc.queryForObject("SELECT setup_state FROM organization_settings", String.class));
  }

  @Test
  void failedMediaCleanupPersistsGateAndCanResumeAfterProcessRestartWithFreshAuthentication() {
    var unavailable =
        new ManagedMediaReset(properties, environment) {
          @Override
          public void clean(String fingerprint) throws IOException {
            throw new IOException("simulated local path must not leak");
          }
        };
    var first = service(unavailable);
    var prepared = first.prepare(system, 0, "initial", PASSWORD, null);
    var failed = confirm(first, prepared, 0, "initial", false);
    assertEquals("RESET_FAILED", failed.state());
    assertEquals("MEDIA", failed.step());
    assertEquals("MEDIA_CLEANUP_FAILED", failed.failureCode());
    assertThrows(
        ContractProblem.class,
        () -> new TransactionTemplate(manager).executeWithoutResult(s -> guard.acquire(false)));
    assertThrows(
        SecurityException.class,
        () -> first.prepare(system, 0, "stale", PASSWORD, failed.operationId()));
    // Simulate an interrupted replacement worker. Its durable lease must block recovery
    // until expiry, after which the already-cleared database step is not repeated.
    jdbc.update("UPDATE organization_settings SET setup_state='RESETTING' WHERE id=1");
    jdbc.update(
        "UPDATE system_reset_operations SET state='RESETTING',lease_id=?,lease_expires_at=now()+interval '90 seconds' WHERE id=?",
        UUID.randomUUID(),
        failed.operationId());
    assertEquals(
        "RESET_BUSY",
        assertThrows(
                ContractProblem.class,
                () -> first.prepare(system, 1, "fresh-login", PASSWORD, failed.operationId()))
            .code());
    jdbc.update(
        "UPDATE system_reset_operations SET lease_expires_at=now()-interval '1 second' WHERE id=?",
        failed.operationId());
    var restarted = service(media);
    var recovery = restarted.prepare(system, 1, "fresh-login", PASSWORD, failed.operationId());
    var completed = confirm(restarted, recovery, 1, "fresh-login", true);
    assertEquals("COMPLETED", completed.state());
    assertEquals(failed.operationId(), completed.operationId());
    assertEquals(
        1, jdbc.queryForObject("SELECT count(*) FROM system_reset_operations", Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT credential_version FROM users WHERE id=?", Integer.class, system));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM system_reset_events WHERE event_key='MEDIA_CLEANUP_FAILED'",
            Integer.class));
  }

  @Test
  void resetWaitsForGuardedWriteBeforeConsumingTokenAndOffReasonStillRequiresConfirmation()
      throws Exception {
    jdbc.update(
        "INSERT INTO reason_policy_overrides(operation_key,mode) VALUES ('system.factory_reset','OFF')");
    var prepared = service.prepare(system, 0, "session", PASSWORD, null);
    var acquired = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var writer =
          executor.submit(
              () ->
                  new TransactionTemplate(manager)
                      .executeWithoutResult(
                          s -> {
                            guard.acquire(false);
                            acquired.countDown();
                            try {
                              if (!release.await(2, TimeUnit.SECONDS))
                                throw new IllegalStateException("Test writer timed out");
                            } catch (InterruptedException interrupted) {
                              Thread.currentThread().interrupt();
                              throw new IllegalStateException(interrupted);
                            }
                            jdbc.update(
                                "UPDATE letter_revisions SET title='committed before reset'");
                          }));
      assertTrue(acquired.await(2, TimeUnit.SECONDS));
      var reset =
          executor.submit(
              () ->
                  service.reset(
                      system,
                      0,
                      "session",
                      prepared.token(),
                      prepared.confirmation(),
                      3,
                      null,
                      false));
      try {
        assertThrows(TimeoutException.class, () -> reset.get(100, TimeUnit.MILLISECONDS));
        assertNull(
            jdbc.queryForObject(
                "SELECT consumed_at FROM system_reset_authorizations", java.sql.Timestamp.class));
      } finally {
        release.countDown();
      }
      writer.get(5, TimeUnit.SECONDS);
      assertEquals("COMPLETED", reset.get(10, TimeUnit.SECONDS).state());
    }
  }

  private FactoryResetService service(ManagedMediaReset cleaner) {
    return new FactoryResetService(
        jdbc,
        guard,
        new AccountAuthorityReader(jdbc),
        new ReasonPolicyService(jdbc),
        new LoginThrottle(),
        cleaner,
        new MediaFiles(jdbc, manager, properties, 86400, 3600),
        environment,
        manager);
  }

  private FactoryResetService.Status confirm(
      FactoryResetService service,
      FactoryResetService.Prepared prepared,
      int credential,
      String session,
      boolean resume) {
    return service.reset(
        system,
        credential,
        session,
        prepared.token(),
        prepared.confirmation(),
        prepared.expectedVersion(),
        "Reset disposable test organization",
        resume);
  }
}
