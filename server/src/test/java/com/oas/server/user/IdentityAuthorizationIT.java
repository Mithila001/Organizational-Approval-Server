package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class IdentityAuthorizationIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void liveSnapshotResolvesOverridesTargetsAndIndependentScopes() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var role = UUID.randomUUID();
    var unit = UUID.randomUUID();
    var other = UUID.randomUUID();
    var actor = UUID.randomUUID();
    var workflow = UUID.randomUUID();
    jdbc.update("INSERT INTO roles(id,role_key,display_name) VALUES (?,'staff','Staff')", role);
    jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES (?,'Home'),(?,'Other')", unit, other);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password) VALUES (?,?,?,'staff','Staff','unused','ACTIVE',false)
        """,
        actor,
        role,
        unit);
    jdbc.update(
        """
        INSERT INTO role_grants(role_id,permission_id)
          SELECT ?,id FROM permissions WHERE permission_key IN ('letter.read','user.disable')
        """,
        role);
    jdbc.update(
        """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'DENY' FROM permissions WHERE permission_key='user.disable'
        """,
        actor);
    jdbc.update(
        """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'ALLOW' FROM permissions WHERE permission_key='letter.verify'
        """,
        actor);
    jdbc.update("INSERT INTO role_operation_targets VALUES (?,'user.read',?)", role, role);
    jdbc.update("INSERT INTO workflows(id,name,mode) VALUES (?,'Workflow','OPEN')", workflow);
    jdbc.update("INSERT INTO user_workflow_scopes VALUES (?,'SELECTED_WORKFLOWS')", actor);
    jdbc.update(
        "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES (?,?)", actor, workflow);
    jdbc.update("INSERT INTO user_unit_scopes VALUES (?,'OWN_UNIT')", actor);
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                "INSERT INTO user_unit_scope_units(user_id,unit_id) VALUES (?,?)", actor, other));
    assertThrows(
        DataIntegrityViolationException.class,
        () ->
            jdbc.update(
                """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'ALLOW' FROM permissions WHERE permission_key='user.disable'
        """,
                actor));

    var reader = new AccountAuthorityReader(jdbc);
    assertFalse(reader.read(actor).available());
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE'");
    var authority = reader.read(actor);
    assertEquals(Set.of("letter.read", "letter.verify"), authority.capabilities());
    assertTrue(AuthorizationPolicy.privileged(authority));
    assertTrue(AuthorizationPolicy.permitsTarget(authority, "user.read", role, unit));
    assertFalse(AuthorizationPolicy.permitsTarget(authority, "user.read", role, other));
    assertTrue(authority.scope().includesWorkflow(workflow));
    assertThrows(
        SecurityException.class,
        () ->
            AuthorizationPolicy.requireProtected(
                authority, com.oas.server.security.ProtectedOperation.SETUP));

    var tx =
        new org.springframework.transaction.support.TransactionTemplate(
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
    var service =
        new AccountLifecycleService(
            jdbc,
            new AuthorizationGuard(jdbc),
            reader,
            new ReasonPolicyService(jdbc),
            new WorkflowIntegrityValidator(jdbc),
            new AuditWriter(jdbc),
            event -> {});
    var managerRole = UUID.randomUUID();
    var emptyRole = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'manager','Manager'),(?,'empty','Empty')",
        managerRole,
        emptyRole);
    jdbc.update(
        """
        INSERT INTO role_grants(role_id,permission_id)
        SELECT ?,id FROM permissions WHERE permission_key IN ('user.create','user.role_change','user.permission_override')
        """,
        role);
    jdbc.update(
        """
        INSERT INTO role_grants(role_id,permission_id)
        SELECT ?,id FROM permissions WHERE permission_key='user.read'
        """,
        managerRole);
    jdbc.update(
        """
        INSERT INTO role_operation_targets VALUES
          (?,'user.create.destination',?),(?,'user.role_change.destination',?),
          (?,'user.role_change.target',?),(?,'user.create.destination',?),
          (?,'user.permission_override',?)
        """,
        role,
        managerRole,
        role,
        managerRole,
        role,
        emptyRole,
        role,
        emptyRole,
        role,
        emptyRole);
    jdbc.update(
        """
        INSERT INTO role_delegable_permissions
        SELECT ?,id FROM permissions WHERE permission_key='letter.read'
        """,
        role);

    var manager =
        tx.execute(
            status ->
                service.provision(
                    actor, "manager", "Manager", managerRole, unit, "test-password-123"));
    assertEquals(managerRole, manager.roleId());
    assertTrue(AuthorizationPolicy.privileged(reader.read(manager.id())));
    assertThrows(
        IdentityAdminService.MissingIdentity.class,
        () ->
            tx.execute(
                status ->
                    service.provision(
                        actor, "outside", "Outside", managerRole, other, "test-password-123")));
    var staff =
        tx.execute(
            status ->
                service.provision(actor, "plain", "Plain", emptyRole, unit, "test-password-123"));

    var su = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,account_status,
          must_change_password,principal_kind) VALUES (?,'sys','System','unused','ACTIVE',false,'SUPER_USER')
        """,
        su);
    // Scope extensions and workflow selections are independent.
    jdbc.update("UPDATE user_unit_scopes SET mode='OWN_AND_SELECTED' WHERE user_id=?", actor);
    jdbc.update("INSERT INTO user_unit_scope_units(user_id,unit_id) VALUES (?,?)", actor, other);
    assertTrue(reader.read(actor).scope().includesUnit(unit, other));
    jdbc.update("DELETE FROM user_unit_scope_units WHERE user_id=?", actor);
    jdbc.update("UPDATE user_unit_scopes SET mode='ALL_UNITS' WHERE user_id=?", actor);
    assertTrue(reader.read(actor).scope().includesUnit(unit, UUID.randomUUID()));
    jdbc.update("UPDATE user_unit_scopes SET mode='OWN_UNIT' WHERE user_id=?", actor);
    jdbc.update("DELETE FROM user_workflow_scope_items WHERE user_id=?", actor);
    jdbc.update("UPDATE user_workflow_scopes SET mode='ALL_WORKFLOWS' WHERE user_id=?", actor);
    assertTrue(reader.read(actor).scope().includesWorkflow(UUID.randomUUID()));

    // Transfer clears unit extensions, but retains the independent workflow scope.
    jdbc.update("INSERT INTO user_unit_scopes VALUES (?,'OWN_AND_SELECTED')", staff.id());
    jdbc.update(
        "INSERT INTO user_unit_scope_units(user_id,unit_id) VALUES (?,?)", staff.id(), other);
    jdbc.update("INSERT INTO user_workflow_scopes VALUES (?,'ALL_WORKFLOWS')", staff.id());
    jdbc.update("INSERT INTO role_operation_targets VALUES (?,'user.transfer',?)", role, emptyRole);
    jdbc.update(
        "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key='user.transfer'",
        role);
    jdbc.update("UPDATE user_unit_scopes SET mode='ALL_UNITS' WHERE user_id=?", actor);
    tx.executeWithoutResult(
        status -> service.reassign(su, staff.id(), 0, other, "transfer", false));
    assertEquals(other, reader.read(staff.id()).unitId());
    assertEquals(
        com.oas.server.security.AdministrativeScope.UnitMode.OWN_UNIT,
        reader.read(staff.id()).scope().unitMode());
    assertEquals(
        com.oas.server.security.AdministrativeScope.WorkflowMode.ALL_WORKFLOWS,
        reader.read(staff.id()).scope().workflowMode());
    tx.executeWithoutResult(
        status -> service.reassign(su, staff.id(), 1, unit, "transfer back", false));

    jdbc.update(
        "UPDATE user_workflow_scopes SET mode='SELECTED_WORKFLOWS' WHERE user_id=?", staff.id());

    long auditBefore = jdbc.queryForObject("SELECT count(*) FROM audit_events", Long.class);
    assertThrows(
        IdentityAdminService.StaleUser.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    service.override(
                        actor,
                        staff.id(),
                        0,
                        java.util.List.of(
                            new AccountLifecycleService.Override(
                                "letter.read", AccountLifecycleService.Effect.ALLOW)),
                        "stale")));
    assertEquals(auditBefore, jdbc.queryForObject("SELECT count(*) FROM audit_events", Long.class));
    assertTrue(reader.read(staff.id()).capabilities().isEmpty());

    // An administrator cannot alter a privileged account even if the role is an allowed target.
    jdbc.update(
        "INSERT INTO role_operation_targets VALUES (?,'user.permission_override',?)",
        role,
        managerRole);
    assertThrows(
        com.oas.server.common.ContractProblem.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    service.override(
                        actor,
                        manager.id(),
                        0,
                        java.util.List.of(
                            new AccountLifecycleService.Override(
                                "letter.read", AccountLifecycleService.Effect.ALLOW)),
                        "denied")));
    jdbc.update(
        """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.verify'
        """,
        staff.id());
    assertThrows(
        SecurityException.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    service.override(
                        actor,
                        staff.id(),
                        2,
                        java.util.List.of(
                            new AccountLifecycleService.Override(
                                "letter.verify", AccountLifecycleService.Effect.INHERIT)),
                        "denied")));
    assertEquals(
        "DENY",
        jdbc.queryForObject(
            """
        SELECT effect FROM user_permission_overrides x JOIN permissions p ON p.id=x.permission_id
          WHERE x.user_id=? AND p.permission_key='letter.verify'
        """,
            String.class,
            staff.id()));

    assertThrows(
        SecurityException.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    service.override(
                        actor,
                        staff.id(),
                        2,
                        java.util.List.of(
                            new AccountLifecycleService.Override(
                                "letter.read", AccountLifecycleService.Effect.ALLOW),
                            new AccountLifecycleService.Override(
                                "letter.verify", AccountLifecycleService.Effect.INHERIT)),
                        "check atomic rollback")));
    assertTrue(reader.read(staff.id()).capabilities().isEmpty());
    tx.executeWithoutResult(
        status ->
            service.override(
                actor,
                staff.id(),
                2,
                java.util.List.of(
                    new AccountLifecycleService.Override(
                        "letter.read", AccountLifecycleService.Effect.ALLOW)),
                "grant read"));
    tx.executeWithoutResult(
        status -> service.reassign(actor, staff.id(), 3, managerRole, "promote", true));
    assertEquals(managerRole, reader.read(staff.id()).roleId());
    assertEquals(Set.of("user.read"), reader.read(staff.id()).capabilities());
    assertEquals(
        com.oas.server.security.AdministrativeScope.WorkflowMode.SELECTED_WORKFLOWS,
        reader.read(staff.id()).scope().workflowMode());

    for (var action :
        java.util.List.of(
            AccountLifecycleService.Action.DISABLE, AccountLifecycleService.Action.SUSPEND)) {
      assertThrows(
          com.oas.server.common.ContractProblem.class,
          () ->
              tx.executeWithoutResult(status -> service.change(su, su, 0, action, "reason", null)));
    }
    assertThrows(
        com.oas.server.common.ContractProblem.class,
        () ->
            tx.executeWithoutResult(
                status -> service.reassign(su, su, 0, emptyRole, "reason", true)));
    var config =
        new IdentityConfigurationService(
            jdbc,
            new AuthorizationGuard(jdbc),
            reader,
            new ReasonPolicyService(jdbc),
            new WorkflowIntegrityValidator(jdbc),
            new AuditWriter(jdbc));
    tx.executeWithoutResult(
        status ->
            config.changeRolePermissions(
                su,
                role,
                0,
                Set.of("user.create", "letter.read", "user.disable"),
                "replace defaults"));
    assertTrue(reader.read(actor).capabilities().contains("letter.verify"));
    assertFalse(reader.read(actor).capabilities().contains("user.disable"));

    assertThrows(
        com.oas.server.common.ContractProblem.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    service.override(
                        su,
                        actor,
                        0,
                        java.util.List.of(
                            new AccountLifecycleService.Override(
                                "letter.read", AccountLifecycleService.Effect.DENY)),
                        "deny read")));
    assertTrue(reader.read(actor).capabilities().contains("letter.read"));
    assertEquals(
        0L, jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, actor));
    assertThrows(
        com.oas.server.common.ContractProblem.class,
        () ->
            tx.executeWithoutResult(
                status ->
                    config.changeRolePermissions(su, role, 1, Set.of("letter.verify"), "invalid")));
    assertEquals(1L, jdbc.queryForObject("SELECT version FROM roles WHERE id=?", Long.class, role));

    // The writer owns the exclusive guard before the other transaction attempts its action.
    var attempted = new java.util.concurrent.CountDownLatch(1);
    try (var threads = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var pending =
          new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<?>>();
      tx.executeWithoutResult(
          status -> {
            new AuthorizationGuard(jdbc).lock(true);
            jdbc.update(
                """
            INSERT INTO user_permission_overrides(user_id,permission_id,effect)
              SELECT ?,id,'DENY' FROM permissions WHERE permission_key='user.create'
            """,
                actor);
            pending.set(
                threads.submit(
                    () -> {
                      attempted.countDown();
                      assertThrows(
                          SecurityException.class,
                          () ->
                              tx.execute(
                                  status2 ->
                                      service.provision(
                                          actor,
                                          "stale",
                                          "Stale",
                                          managerRole,
                                          unit,
                                          "test-password-123")));
                    }));
            try {
              assertTrue(attempted.await(2, java.util.concurrent.TimeUnit.SECONDS));
              long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
              boolean waiting = false;
              while (System.nanoTime() < deadline && !waiting) {
                waiting =
                    Boolean.TRUE.equals(
                        jdbc.queryForObject(
                            """
                    SELECT EXISTS(SELECT 1 FROM pg_locks WHERE locktype='advisory' AND NOT granted)
                    """,
                            Boolean.class));
                if (!waiting) Thread.sleep(20);
              }
              assertTrue(waiting, "Action must wait on the authorization guard");

            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
              throw new AssertionError(e);
            }
          });
      pending.get().get(5, java.util.concurrent.TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AssertionError(e);
    } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
      throw new AssertionError(e);
    }
    assertEquals(
        0, jdbc.queryForObject("SELECT count(*) FROM users WHERE username='stale'", Integer.class));

    var jwt =
        org.springframework.security.oauth2.jwt.Jwt.withTokenValue("existing")
            .header("alg", "RS256")
            .subject(actor.toString())
            .claim("credential_version", 0)
            .build();
    org.springframework.security.core.context.SecurityContextHolder.getContext()
        .setAuthentication(
            new org.springframework.security.oauth2.server.resource.authentication
                .JwtAuthenticationToken(jwt));
    try {
      assertThrows(
          SecurityException.class,
          () ->
              tx.execute(
                  status ->
                      service.provision(
                          actor, "jwt-denied", "Denied", managerRole, unit, "test-password-123")));
      var filter =
          new com.oas.server.security.LiveAccountFilter(
              jdbc, new tools.jackson.databind.json.JsonMapper());
      jdbc.update(
          "UPDATE users SET account_status='SUSPENDED',credential_version=credential_version+1 WHERE id=?",
          actor);
      var request = new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/v1/users");
      var response = new org.springframework.mock.web.MockHttpServletResponse();
      try {
        filter.doFilter(request, response, (req, res) -> fail("Suspended JWT reached controller"));
      } catch (java.io.IOException | jakarta.servlet.ServletException e) {
        throw new AssertionError(e);
      }
      assertEquals(401, response.getStatus());
    } finally {
      org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }
  }
}
