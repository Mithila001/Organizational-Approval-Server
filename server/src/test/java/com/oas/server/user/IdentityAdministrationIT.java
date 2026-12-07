package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ListQuery;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class IdentityAdministrationIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void bootstrapIsIdempotentAndSuspensionCommitsDespiteLegacyOccupancy() {
    var source =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var manager = new DataSourceTransactionManager(source);
    var tx = new TransactionTemplate(manager);
    var audit = new AuditWriter(jdbc);
    var environment =
        new org.springframework.mock.env.MockEnvironment()
            .withProperty("OAS_BOOTSTRAP_ENABLED", "true")
            .withProperty("OAS_BOOTSTRAP_USERNAME", "legacy.root")
            .withProperty("OAS_BOOTSTRAP_DISPLAY_NAME", "Root")
            .withProperty("OAS_BOOTSTRAP_PASSWORD", "temporary-password-123");
    var bootstrap = new IdentityBootstrap(environment, jdbc, audit, manager);
    assertThrows(ContractProblem.class, () -> bootstrap.run(null));
    bootstrap.createInitialIdentity("root", "Root", "temporary-password-123");
    bootstrap.createInitialIdentity("other", "Other", "different-password-123");
    // Existing protected accounts remain startup-compatible with legacy configuration.
    bootstrap.run(null);
    var actor = jdbc.queryForObject("SELECT id FROM users WHERE username='root'", UUID.class);
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class));
    assertEquals(
        0, jdbc.queryForObject("SELECT count(*) FROM organizational_units", Integer.class));
    assertTrue(audit.actorSnapshot(actor).contains("SUPER_USER"));
    jdbc.update("UPDATE users SET must_change_password=false WHERE id=?", actor);

    var unit = UUID.randomUUID();
    var role = UUID.randomUUID();
    var target = UUID.randomUUID();
    var workflow = UUID.randomUUID();
    var node = UUID.randomUUID();
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?, 'Office')", unit);
    jdbc.update("INSERT INTO roles(id,role_key,display_name) VALUES (?, 'staff', 'Staff')", role);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password) VALUES (?,?,?,'staff','Staff','unused','ACTIVE',false)
        """,
        target,
        role,
        unit);
    jdbc.update("INSERT INTO workflows(id,name,mode) VALUES (?,'Flow','OPEN')", workflow);
    jdbc.update("INSERT INTO workflow_nodes(id,workflow_id) VALUES (?,?)", node, workflow);
    jdbc.update(
        """
        INSERT INTO node_occupancies(id,workflow_id,node_id,user_id,unit_id_at_start)
        VALUES (gen_random_uuid(),?,?,?,?)
        """,
        workflow,
        node,
        target,
        unit);

    var accounts =
        new AccountLifecycleService(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new WorkflowIntegrityValidator(jdbc),
            audit,
            event -> {});
    var setup =
        assertThrows(
            ContractProblem.class,
            () ->
                tx.executeWithoutResult(
                    status ->
                        accounts.change(
                            actor, target, 0, AccountLifecycleService.Action.SUSPEND, null, null)));
    assertEquals("SETUP_INCOMPLETE", setup.code());
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
    var configuration =
        new IdentityConfigurationService(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new WorkflowIntegrityValidator(jdbc),
            audit);
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name,active) VALUES (gen_random_uuid(),'a_inactive','A inactive',false),(gen_random_uuid(),'z_active','Z active',true)");
    var firstPage =
        tx.execute(
            s ->
                configuration.roles(
                    actor, new ListQuery(0, 1, "", ListQuery.Direction.ASC), "key"));
    var secondPage =
        tx.execute(
            s ->
                configuration.roles(
                    actor, new ListQuery(2, 1, "", ListQuery.Direction.ASC), "key"));
    assertTrue(firstPage.items().getFirst().active());
    assertFalse(secondPage.items().getFirst().active());
    var descending =
        tx.execute(
            s ->
                configuration.roles(
                    actor, new ListQuery(0, 10, "", ListQuery.Direction.DESC), "key"));
    assertEquals(
        java.util.List.of("z_active", "staff", "a_inactive"),
        descending.items().stream().map(IdentityConfigurationService.Role::key).toList());
    UUID missing = UUID.randomUUID();
    assertThrows(
        IdentityAdminService.MissingIdentity.class,
        () -> tx.execute(s -> configuration.rolePermissions(actor, missing)));
    assertThrows(
        IdentityAdminService.MissingIdentity.class,
        () -> tx.execute(s -> configuration.updateUnit(actor, missing, 0, "Missing", null)));

    tx.executeWithoutResult(
        status ->
            new WorkflowIntegrityValidator(jdbc)
                .validateProspectiveChange(
                    new com.oas.server.workflow.validation.AuthorityChangeSet(
                        com.oas.server.workflow.validation.AuthorityChangeSet.Kind.DISABLE,
                        java.util.Map.of(
                            target,
                            new com.oas.server.workflow.validation.AuthorityChangeSet.Actor(
                                target, true, false, role, unit, java.util.Set.of())),
                        java.util.Set.of())));
    tx.executeWithoutResult(
        status ->
            accounts.change(actor, target, 0, AccountLifecycleService.Action.SUSPEND, null, null));
    assertEquals(
        "SUSPENDED",
        jdbc.queryForObject("SELECT account_status FROM users WHERE id=?", String.class, target));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT credential_version FROM users WHERE id=?", Integer.class, target));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM account_security_impacts WHERE user_id=? AND account_version=1",
            Integer.class,
            target));
    assertEquals(
        actor,
        jdbc.queryForObject(
            "SELECT actor_user_id FROM audit_events WHERE action_key='user.emergency_suspend'",
            UUID.class));
  }
}
