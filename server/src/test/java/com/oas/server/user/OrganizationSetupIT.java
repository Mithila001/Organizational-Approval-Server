package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.policy.PolicyMetadataService;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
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
class OrganizationSetupIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");

  @Test
  void setupRequiresReadinessAndCannotReopenAfterFinalization() {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    var service =
        new SetupStatusService(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new AuditWriter(jdbc));
    UUID system = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
        VALUES (?,'system','System','unused','ACTIVE',false,'SUPER_USER')
        """,
        system);
    assertFalse(tx.execute(s -> service.readiness(system, 0)).ready());
    assertThrows(SecurityException.class, () -> tx.execute(s -> service.readiness(system, 1)));
    assertEquals(
        "SETUP_NOT_READY",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> service.finalizeSetup(system, 0, 0, null)))
            .code());
    tx.execute(s -> service.organization(system, 0, 0, "Example", false));
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> service.organization(system, 0, 0, "Other", false)))
            .code());
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Office')", UUID.randomUUID());
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'EMPLOYEE','Employee')",
        UUID.randomUUID());
    UUID draft = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO profile_field_definitions(id,field_key,label,value_type) VALUES (?,'extension','Extension','SHORT_TEXT')",
        draft);
    assertTrue(tx.execute(s -> service.status(system, 0)).readinessAvailable());
    assertTrue(
        tx.execute(s -> service.readiness(system, 0)).issues().stream()
            .anyMatch(issue -> issue.code().equals("PROFILE_DRAFT_FIELDS")));
    assertEquals(
        "SETUP_NOT_READY",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> service.finalizeSetup(system, 0, 1, null)))
            .code());
    jdbc.update("UPDATE profile_field_definitions SET lifecycle='RETIRED' WHERE id=?", draft);
    jdbc.update(
        """
        INSERT INTO role_grants(role_id,permission_id)
        SELECT r.id,p.id FROM roles r,permissions p WHERE r.role_key='EMPLOYEE' AND p.permission_key='letter.approve'
        """);
    assertTrue(
        tx.execute(s -> service.readiness(system, 0)).issues().stream()
            .anyMatch(issue -> issue.code().equals("INVALID_ROLE_CAPABILITIES")));
    jdbc.update("DELETE FROM role_grants");
    assertTrue(tx.execute(s -> service.readiness(system, 0)).ready());
    assertEquals("ACTIVE", tx.execute(s -> service.finalizeSetup(system, 0, 1, null)).state());
    assertEquals(
        "SETUP_CLOSED",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> service.finalizeSetup(system, 0, 2, null)))
            .code());
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_events WHERE action_key='system.setup.finalize'",
            Integer.class));
    var policy =
        new PolicyMetadataService(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new AuditWriter(jdbc));
    assertThrows(SecurityException.class, () -> tx.execute(s -> policy.policies(system, 1)));
    var changed = new java.util.HashMap<>(tx.execute(s -> policy.policies(system, 0)).operations());
    changed.put("letter.reject", ReasonPolicyService.Mode.OFF);
    assertEquals(1, tx.execute(s -> policy.update(system, 0, 0, changed, null)).policyRevision());
    assertEquals(
        "STALE_POLICY",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> policy.update(system, 0, 0, changed, null)))
            .code());
    assertNull(tx.execute(s -> new ReasonPolicyService(jdbc).check("letter.reject", " ")));
    assertEquals(
        "REASON_POLICY_MISMATCH",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.execute(s -> new ReasonPolicyService(jdbc).check("letter.reject", "reason")))
            .code());
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_events WHERE action_key='system.policy.update'",
            Integer.class));
  }
}
