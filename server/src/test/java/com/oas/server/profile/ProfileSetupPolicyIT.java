package com.oas.server.profile;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ListQuery;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.user.AccountLifecycleService;
import com.oas.server.user.IdentityAdminService;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
class ProfileSetupPolicyIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");

  @Test
  void creationRequirednessPrivateProjectionAndRetainedValuesShareLiveScopedAuthority() {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    var guard = new AuthorizationGuard(jdbc);
    var authority = new AccountAuthorityReader(jdbc);
    var audit = new AuditWriter(jdbc);
    var reasons = new ReasonPolicyService(jdbc);
    var fields = new ProfileFieldService(jdbc, guard, authority, reasons, audit);
    var profiles = new ProfileService(jdbc, new ProfileAccess(jdbc, guard, authority, audit));
    var accounts =
        new AccountLifecycleService(
            jdbc,
            guard,
            authority,
            reasons,
            new WorkflowIntegrityValidator(jdbc),
            audit,
            event -> {});
    UUID system = UUID.randomUUID(),
        admin = UUID.randomUUID(),
        staffRole = UUID.randomUUID(),
        adminRole = UUID.randomUUID(),
        unit = UUID.randomUUID(),
        outside = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,principal_kind,account_status,must_change_password)
        VALUES(?,'system','System','unused','SUPER_USER','ACTIVE',false)
        """,
        system);
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES(?,'staff','Staff'),(?,'admin','Admin')",
        staffRole,
        adminRole);
    jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES(?,'Office'),(?,'Other office')",
        unit,
        outside);
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
    UUID missingField = UUID.randomUUID();
    var missing =
        assertThrows(
            ContractProblem.class, () -> tx.execute(s -> fields.get(system, 0, missingField)));
    assertEquals("RESOURCE_NOT_FOUND", missing.code());
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES(?,?,?,'admin','Admin','unused','ACTIVE',false)
        """,
        admin,
        adminRole,
        unit);
    grant(jdbc, adminRole, "user.create");
    assertThrows(
        SecurityException.class, () -> tx.execute(s -> fields.get(admin, 0, missingField)));
    for (String operation : List.of("user.create.destination", "user.read", "user.profile_edit"))
      jdbc.update(
          "INSERT INTO role_operation_targets(role_id,operation_key,target_role_id) VALUES(?,?,?)",
          adminRole,
          operation,
          staffRole);

    var secretDraft =
        tx.execute(
            s ->
                fields.create(
                    system, 0, field("employee_number", true, false, false, Set.of()), null));
    assertEquals(List.of("PROFILE_DRAFT_FIELDS"), fields.readinessIssues());
    var secret = tx.execute(s -> fields.transition(system, 0, secretDraft.id(), 0, "ACTIVE", null));
    assertEquals(List.of(), fields.readinessIssues());
    var contactDraft =
        tx.execute(
            s ->
                fields.create(
                    system, 0, field("contact", false, true, true, Set.of(staffRole)), null));
    var contact =
        tx.execute(s -> fields.transition(system, 0, contactDraft.id(), 0, "ACTIVE", null));
    assertThrows(SecurityException.class, () -> tx.execute(s -> fields.get(admin, 0, secret.id())));
    assertEquals(
        "PROFILE_REQUIRED",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.execute(
                        s ->
                            accounts.provision(
                                admin,
                                "missing",
                                "Missing",
                                staffRole,
                                unit,
                                "temporary-password-123",
                                Map.of())))
            .code());
    assertEquals(
        0,
        jdbc.queryForObject("SELECT count(*) FROM users WHERE username='missing'", Integer.class));
    // No user.profile_edit grant is required when user.create authorizes initial values.
    var user =
        tx.execute(
            s ->
                accounts.provision(
                    admin,
                    "employee",
                    "Employee",
                    staffRole,
                    unit,
                    "temporary-password-123",
                    Map.of(secret.id(), "EMP-001", contact.id(), "Initial contact")));
    jdbc.update("UPDATE users SET must_change_password=false WHERE id=?", user.id());
    var own = tx.execute(s -> profiles.get(user.id(), 0, user.id(), false));
    assertEquals(List.of(contact.id()), own.fields().stream().map(v -> v.field().id()).toList());
    assertThrows(
        SecurityException.class, () -> tx.execute(s -> profiles.get(user.id(), 0, admin, false)));
    assertThrows(
        SecurityException.class,
        () -> tx.execute(s -> profiles.get(user.id(), 0, user.id(), true)));

    var managedDraft =
        tx.execute(
            s ->
                fields.create(
                    system, 0, field("managed_required", true, false, false, Set.of()), null));
    var managed =
        tx.execute(s -> fields.transition(system, 0, managedDraft.id(), 0, "ACTIVE", null));
    var selfDraft =
        tx.execute(
            s ->
                fields.create(system, 0, field("self_required", true, true, true, Set.of()), null));
    var self = tx.execute(s -> fields.transition(system, 0, selfDraft.id(), 0, "ACTIVE", null));
    assertEquals(
        List.of(self.id()),
        tx.execute(s -> profiles.get(user.id(), 0, user.id(), false)).missingRequiredFieldIds());
    var invalidValues =
        assertThrows(
            ContractProblem.class,
            () ->
                tx.execute(
                    s ->
                        profiles.patch(
                            user.id(),
                            0,
                            user.id(),
                            0,
                            null,
                            Map.of(self.id(), "x".repeat(251), contact.id(), "y".repeat(251)))));
    assertEquals("INVALID_PROFILE_VALUES", invalidValues.code());
    assertEquals(2, ((List<?>) invalidValues.properties().get("errors")).size());
    assertEquals(
        "PROFILE_REQUIRED",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.execute(
                        s ->
                            profiles.patch(
                                user.id(),
                                0,
                                user.id(),
                                0,
                                null,
                                Map.of(contact.id(), "No commit"))))
            .code());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            tx.execute(
                s ->
                    profiles.patch(
                        user.id(),
                        0,
                        user.id(),
                        0,
                        null,
                        Map.of(self.id(), "Self complete", managed.id(), "Not allowed"))));
    assertEquals(
        0L, jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, user.id()));
    var edited =
        tx.execute(
            s ->
                profiles.patch(
                    user.id(),
                    0,
                    user.id(),
                    0,
                    "Renamed employee",
                    Map.of(self.id(), "Self complete", contact.id(), "Updated private contact")));
    assertEquals(1L, edited.version());
    assertTrue(edited.missingRequiredFieldIds().isEmpty());
    assertEquals(
        "PROFILE_REQUIRED",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> profiles.patch(system, 0, user.id(), 1, null, Map.of())))
            .code());
    tx.execute(
        s ->
            profiles.patch(
                system, 0, user.id(), 1, null, Map.of(managed.id(), "Managed private value")));
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(s -> profiles.patch(user.id(), 0, user.id(), 1, null, Map.of())))
            .code());

    grant(jdbc, adminRole, "user.read");
    grant(jdbc, adminRole, "user.profile_edit");
    assertEquals(4, tx.execute(s -> profiles.get(admin, 0, user.id(), false)).fields().size());
    UUID foreign = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES(?,?,?,'foreign','Foreign','unused','ACTIVE',false)
        """,
        foreign,
        staffRole,
        outside);
    assertThrows(
        IdentityAdminService.MissingIdentity.class,
        () -> tx.execute(s -> profiles.get(admin, 0, foreign, false)));
    assertThrows(
        IdentityAdminService.MissingIdentity.class,
        () -> tx.execute(s -> profiles.patch(admin, 0, foreign, 0, null, Map.of())));
    assertEquals(4, tx.execute(s -> profiles.creationFields(admin, 0, staffRole, unit)).size());
    var incomplete =
        tx.execute(
            s ->
                accounts.users(
                    admin,
                    new ListQuery(0, 100, null, null),
                    "displayName",
                    null,
                    null,
                    null,
                    true));
    assertFalse(incomplete.items().stream().anyMatch(u -> u.id().equals(foreign)));

    tx.execute(s -> fields.transition(system, 0, contact.id(), 1, "RETIRED", null));
    assertTrue(
        tx.execute(s -> profiles.get(user.id(), 0, user.id(), false)).fields().stream()
            .noneMatch(v -> v.field().id().equals(contact.id())));
    var history = tx.execute(s -> profiles.get(admin, 0, user.id(), true));
    assertTrue(
        history.fields().stream()
            .anyMatch(v -> v.retained() && "Updated private contact".equals(v.value())));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            tx.execute(
                s ->
                    profiles.patch(
                        user.id(),
                        0,
                        user.id(),
                        2,
                        null,
                        Map.of(contact.id(), "cannot write retired"))));
    tx.execute(s -> fields.transition(system, 0, contact.id(), 2, "ACTIVE", null));
    assertTrue(
        tx.execute(s -> profiles.get(user.id(), 0, user.id(), false)).fields().stream()
            .anyMatch(
                v ->
                    v.field().id().equals(contact.id())
                        && "Updated private contact".equals(v.value())));
    assertEquals(
        "PROFILE_FIELD_IMMUTABLE",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.execute(
                        s ->
                            fields.update(
                                system,
                                0,
                                contact.id(),
                                3,
                                field("renamed_key", false, true, true, Set.of(staffRole)),
                                null)))
            .code());
    // A role transition keeps values and recomputes applicability without requiring backfill.
    jdbc.update("UPDATE users SET role_id=?,version=version+1 WHERE id=?", adminRole, user.id());
    assertTrue(
        tx.execute(s -> profiles.get(user.id(), 0, user.id(), false)).fields().stream()
            .noneMatch(v -> v.field().id().equals(contact.id())));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM user_profile_values WHERE user_id=? AND field_id=?",
            Integer.class,
            user.id(),
            contact.id()));
    assertFalse(
        jdbc.queryForList("SELECT context::text FROM audit_events", String.class).stream()
            .anyMatch(
                context ->
                    context.contains("EMP-001")
                        || context.contains("Updated private contact")
                        || context.contains("Managed private value")));
    jdbc.update("UPDATE users SET credential_version=credential_version+1 WHERE id=?", user.id());
    assertThrows(
        SecurityException.class,
        () -> tx.execute(s -> profiles.get(user.id(), 0, user.id(), false)));
  }

  private static ProfileFieldService.Definition field(
      String key, boolean required, boolean visible, boolean editable, Set<UUID> roles) {
    return new ProfileFieldService.Definition(
        key,
        key,
        "",
        ProfileFieldService.Type.SHORT_TEXT,
        required,
        roles.isEmpty(),
        roles,
        visible,
        editable,
        0,
        null,
        null,
        List.of());
  }

  private static void grant(JdbcTemplate jdbc, UUID role, String capability) {
    jdbc.update(
        "INSERT INTO role_grants(role_id,permission_id) SELECT ?,id FROM permissions WHERE permission_key=?",
        role,
        capability);
  }
}
