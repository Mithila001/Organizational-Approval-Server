package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.workflow.WorkflowConfigurationService;
import com.oas.server.workflow.WorkflowMembershipReader;
import com.oas.server.workflow.WorkflowStaffingService;
import com.oas.server.workflow.WorkflowTree;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class IdentityAdministrationIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void bootstrapLastSuperUserAndScopedHrAuthorityAreProtected() {
    var dataSource =
        new DriverManagerDataSource(
            DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
    Flyway.configure().dataSource(dataSource).load().migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    PlatformTransactionManager manager = new DataSourceTransactionManager(dataSource);
    AuditWriter audit = new AuditWriter(jdbc);
    var environment =
        new MockEnvironment()
            .withProperty("OAS_BOOTSTRAP_ENABLED", "true")
            .withProperty("OAS_BOOTSTRAP_USERNAME", "root")
            .withProperty("OAS_BOOTSTRAP_DISPLAY_NAME", "Root Operator")
            .withProperty("OAS_BOOTSTRAP_PASSWORD", "initial-password-123")
            .withProperty("OAS_BOOTSTRAP_HR_UNIT", "Human Resources")
            .withProperty("OAS_BOOTSTRAP_SU_UNIT", "Executive");
    var bootstrap = new IdentityBootstrap(environment, jdbc, audit, manager);
    bootstrap.run(new DefaultApplicationArguments(new String[0]));
    String initialHash =
        jdbc.queryForObject("SELECT password_hash FROM users WHERE username='root'", String.class);
    assertThrows(
        IllegalStateException.class,
        () -> bootstrap.run(new DefaultApplicationArguments(new String[0])));
    assertEquals(
        initialHash,
        jdbc.queryForObject("SELECT password_hash FROM users WHERE username='root'", String.class));

    UUID superUser = jdbc.queryForObject("SELECT id FROM users WHERE username='root'", UUID.class);
    UUID hrUnit =
        jdbc.queryForObject("SELECT id FROM organizational_units WHERE is_hr", UUID.class);
    UUID finance = UUID.randomUUID();
    UUID legal = UUID.randomUUID();
    UUID staffRole = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES (?,?),(?,?)",
        finance,
        "Finance",
        legal,
        "Legal");
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)", staffRole, "STAFF", "Staff");
    UUID hr = UUID.randomUUID();
    UUID inScope = UUID.randomUUID();
    UUID outOfScope = UUID.randomUUID();
    var encoded = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode("unused-password");
    insertUser(jdbc, hr, "hr.user", "HR User", hrUnit, staffRole, encoded);
    insertUser(jdbc, inScope, "inside", "Inside", finance, staffRole, encoded);
    insertUser(jdbc, outOfScope, "outside", "Outside", legal, staffRole, encoded);
    UUID manage =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE permission_key='user.manage'", UUID.class);
    UUID protectedGrant =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE permission_key='user.transfer'", UUID.class);
    jdbc.update("INSERT INTO role_grants(role_id,permission_id) VALUES (?,?)", staffRole, manage);
    jdbc.update(
        "INSERT INTO individual_grants(user_id,permission_id) SELECT ?,id FROM permissions WHERE permission_key='access.grant_individual'",
        hr);
    jdbc.update("INSERT INTO hr_scopes(hr_user_id,scope_kind) VALUES (?,'SELECTED_UNITS')", hr);
    jdbc.update("INSERT INTO hr_scope_units(hr_user_id,unit_id) VALUES (?,?)", hr, finance);

    var service =
        new IdentityAdminService(
            jdbc, new AuthorizationGuard(jdbc), new WorkflowMembershipReader(jdbc), audit, manager);
    assertEquals(inScope, service.byId(hr, inScope).id());
    assertThrows(SecurityException.class, () -> service.byId(hr, outOfScope));
    assertThrows(SecurityException.class, () -> service.individualPermissions(hr, superUser));
    assertThrows(SecurityException.class, () -> service.individualPermissions(hr, hr));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setIndividualPermissions(hr, inScope, List.of(protectedGrant)));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setEnabled(superUser, superUser, 0, false, "last active account"));
    assertEquals(
        "ACTIVE",
        jdbc.queryForObject(
            "SELECT account_status FROM users WHERE id=?", String.class, superUser));

    UUID workflow = UUID.randomUUID();
    UUID version = UUID.randomUUID();
    UUID node = UUID.randomUUID();
    UUID otherRole = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,?,?)", otherRole, "OTHER", "Other");
    jdbc.update("INSERT INTO workflows(id,name,mode) VALUES (?,?,'CLOSED')", workflow, "Workflow");
    jdbc.update(
        "INSERT INTO workflow_versions(id,workflow_id,version_number) VALUES (?,?,1)",
        version,
        workflow);
    jdbc.update("INSERT INTO workflow_nodes(id,workflow_id) VALUES (?,?)", node, workflow);
    jdbc.update(
        "INSERT INTO workflow_version_nodes(id,workflow_id,version_id,node_id,required_role_id,required_role_name_at_add) VALUES (?,?,?,?,?,?)",
        UUID.randomUUID(),
        workflow,
        version,
        node,
        staffRole,
        "Staff");
    jdbc.update(
        "INSERT INTO node_occupancies(id,workflow_id,node_id,user_id,unit_id_at_start) VALUES (?,?,?,?,?)",
        UUID.randomUUID(),
        workflow,
        node,
        inScope,
        finance);
    assertThrows(
        IllegalArgumentException.class,
        () -> service.changeRole(superUser, inScope, otherRole, 0, "role change"));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setRolePermissions(superUser, staffRole, List.of()));

    UUID review =
        jdbc.queryForObject(
            "SELECT id FROM permissions WHERE permission_key='letter.review'", UUID.class);
    jdbc.update("INSERT INTO role_grants(role_id,permission_id) VALUES (?,?)", staffRole, review);
    jdbc.update(
        "INSERT INTO role_grants(role_id,permission_id) SELECT ?,id FROM permissions WHERE permission_key='letter.acknowledge'",
        staffRole);
    assertThrows(
        IllegalArgumentException.class,
        () -> service.setRolePermissions(superUser, staffRole, List.of(review)));
    assertEquals(
        true,
        jdbc.queryForObject(
            "SELECT must_change_password FROM users WHERE id=?", Boolean.class, superUser));
    jdbc.update("UPDATE users SET must_change_password=false WHERE id=?", superUser);
    jdbc.update(
        "UPDATE users SET must_change_password=false WHERE id IN (?,?)", inScope, outOfScope);
    var workflowGuard = new AuthorizationGuard(jdbc);
    var reader = new com.oas.server.workflow.execution.WorkflowExecutionReader(jdbc);
    var execution =
        new com.oas.server.workflow.execution.WorkflowExecution(
            jdbc,
            new com.oas.server.notification.NotificationService(
                jdbc, workflowGuard, manager, Runnable::run));
    var workflows =
        new WorkflowConfigurationService(jdbc, workflowGuard, audit, execution, reader, manager);
    var created =
        workflows.create(
            superUser,
            "Created workflow",
            List.of(
                new WorkflowTree.Node("root", null, staffRole, inScope),
                new WorkflowTree.Node("leaf", "root", staffRole, outOfScope)));
    assertEquals("CLOSED", created.mode());
    assertEquals(
        2,
        jdbc.queryForObject(
            "SELECT count(*) FROM node_occupancies WHERE workflow_id=? AND ended_at IS NULL",
            Integer.class,
            created.id()));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_changes WHERE workflow_id=? AND change_kind='CREATE'",
            Integer.class,
            created.id()));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM audit_events WHERE target_id=? AND action_key='workflow.create'",
            Integer.class,
            created.id()));
    UUID leafId =
        jdbc.queryForObject(
            "SELECT node_id FROM node_occupancies WHERE workflow_id=? AND user_id=? AND ended_at IS NULL",
            UUID.class,
            created.id(),
            outOfScope);
    var route = new WorkflowMembershipReader(jdbc).routeToRoot(created.versionId(), leafId);
    assertEquals(
        List.of(outOfScope, inScope),
        route.stream().map(WorkflowMembershipReader.RouteNode::occupantUserId).toList());
    var renamed = workflows.rename(superUser, created.id(), "Renamed workflow", 0, "Correction");
    assertEquals(1, renamed.version());
    assertThrows(
        WorkflowConfigurationService.StaleWorkflow.class,
        () -> workflows.rename(superUser, created.id(), "Stale edit", 0, "Correction"));
    assertEquals(
        "Renamed workflow",
        jdbc.queryForObject("SELECT name FROM workflows WHERE id=?", String.class, created.id()));
    assertThrows(
        WorkflowConfigurationService.InvalidMode.class,
        () -> workflows.setDraining(superUser, created.id(), 1, "Drain", true));
    assertEquals("OPEN", workflows.reactivate(superUser, created.id(), 1, "Open").mode());
    assertEquals(
        "DRAINING", workflows.setDraining(superUser, created.id(), 2, "Drain", true).mode());
    assertEquals("OPEN", workflows.setDraining(superUser, created.id(), 3, "Resume", false).mode());
    UUID rootId = route.getLast().nodeId();
    var staffing =
        new WorkflowStaffingService(jdbc, workflowGuard, audit, execution, reader, manager);
    var first = new WorkflowStaffingService.Assignment(created.id(), rootId, inScope, 4);
    var second = new WorkflowStaffingService.Assignment(created.id(), leafId, outOfScope, 4);
    assertThrows(SecurityException.class, () -> staffing.swap(hr, first, second, "Handover"));
    assertEquals(
        inScope,
        jdbc.queryForObject(
            "SELECT user_id FROM node_occupancies WHERE node_id=? AND ended_at IS NULL",
            UUID.class,
            rootId));
    staffing.swap(superUser, first, second, "Handover");
    assertEquals(
        2,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_changes WHERE workflow_id=? AND change_kind='SWAP_OCCUPANTS'",
            Integer.class,
            created.id()));
    assertEquals(
        outOfScope,
        jdbc.queryForObject(
            "SELECT user_id FROM node_occupancies WHERE node_id=? AND ended_at IS NULL",
            UUID.class,
            rootId));
    assertEquals(
        inScope,
        jdbc.queryForObject(
            "SELECT user_id FROM node_occupancies WHERE node_id=? AND ended_at IS NULL",
            UUID.class,
            leafId));
    assertThrows(
        WorkflowConfigurationService.StaleWorkflow.class,
        () -> staffing.swap(superUser, first, second, "Stale"));
    jdbc.update(
        """
        INSERT INTO individual_grants(user_id,permission_id)
        SELECT ?,id FROM permissions WHERE permission_key IN ('workflow.pause','workflow.leaf_manage','workflow.occupant_manage')
        """,
        hr);
    assertThrows(
        SecurityException.class, () -> staffing.pause(hr, created.id(), null, 5, "Outside scope"));
    UUID pause = staffing.pause(superUser, created.id(), null, 5, "Freeze");
    jdbc.update("UPDATE hr_scopes SET scope_kind='ALL_UNITS' WHERE hr_user_id=?", hr);
    UUID hrPause = staffing.pause(hr, created.id(), null, 6, "HR freeze");
    assertEquals(
        "DRAINING",
        workflows.setDraining(superUser, created.id(), 7, "Drain while paused", true).mode());
    assertThrows(
        SecurityException.class,
        () -> staffing.pause(hr, created.id(), pause, 8, "Wrong authority"));
    staffing.pause(hr, created.id(), hrPause, 8, "Lift HR pause");
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_pauses WHERE workflow_id=? AND lifted_at IS NULL",
            Integer.class,
            created.id()));
    staffing.pause(superUser, created.id(), pause, 9, "Lift SU pause");
    UUID another = UUID.randomUUID();
    insertUser(jdbc, another, "another", "Another", finance, staffRole, encoded);
    jdbc.update("UPDATE hr_scopes SET scope_kind='SELECTED_UNITS' WHERE hr_user_id=?", hr);
    assertThrows(
        SecurityException.class,
        () ->
            staffing.addLeaf(
                hr, created.id(), rootId, staffRole, another, 10, "Parent outside scope"));
    UUID newLeaf =
        staffing.addLeaf(hr, created.id(), leafId, staffRole, another, 10, "Parent in scope");
    assertEquals(
        List.of(another, inScope, outOfScope),
        new WorkflowMembershipReader(jdbc)
            .routeToRoot(created.versionId(), newLeaf).stream()
                .map(WorkflowMembershipReader.RouteNode::occupantUserId)
                .toList());
    UUID sibling = UUID.randomUUID();
    insertUser(jdbc, sibling, "sibling", "Sibling", finance, staffRole, encoded);
    UUID siblingNode =
        staffing.addLeaf(superUser, created.id(), rootId, staffRole, sibling, 11, "Add sibling");
    workflows.setDraining(superUser, created.id(), 12, "Restore", false);
    jdbc.update(
        """
        INSERT INTO role_grants(role_id,permission_id)
        SELECT ?,id FROM permissions WHERE permission_key IN ('letter.create','letter.submit')
        """,
        staffRole);
    service.setEnabled(superUser, inScope, 0, false, "Unavailable");
    var reads =
        new com.oas.server.workflow.WorkflowQueries(
            jdbc, new AuthorizationGuard(jdbc), new WorkflowMembershipReader(jdbc), manager);
    assertEquals(false, reads.routeAvailable(created.versionId(), newLeaf));
    assertEquals(true, reads.routeAvailable(created.versionId(), siblingNode));
    assertEquals(
        "ROUTE_UNAVAILABLE",
        reads.eligible(another, 0, 20).items().getFirst().get("unavailableReason"));
    assertEquals(true, reads.eligible(sibling, 0, 20).items().getFirst().get("available"));
  }

  private static void insertUser(
      JdbcTemplate jdbc,
      UUID id,
      String username,
      String displayName,
      UUID unit,
      UUID role,
      String passwordHash) {
    jdbc.update(
        "INSERT INTO users(id,username,display_name,unit_id,role_id,password_hash,account_status,must_change_password) VALUES (?,?,?,?,?,?,'ACTIVE',false)",
        id,
        username,
        displayName,
        unit,
        role,
        passwordHash);
  }
}
