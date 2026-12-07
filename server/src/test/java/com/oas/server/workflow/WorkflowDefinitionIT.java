package com.oas.server.workflow;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ListQuery;
import com.oas.server.letter.LetterService;
import com.oas.server.media.MediaFiles;
import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.user.IdentityConfigurationService;
import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowGraph;
import com.oas.server.workflow.execution.GraphExecution;
import java.util.List;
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
class WorkflowDefinitionIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");

  @Test
  void publicationRequiresStaffingAndKeepsThePreviousVersionPinned() {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    Flyway.configure().dataSource(source).load().migrate();
    var jdbc = new JdbcTemplate(source);
    var tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    var definitions =
        new WorkflowDefinitions(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new AuditWriter(jdbc));
    UUID unit = UUID.randomUUID();
    UUID role = UUID.randomUUID();
    UUID actor = UUID.randomUUID();
    UUID otherUnit = UUID.randomUUID();
    UUID otherAccount = UUID.randomUUID();
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Office')", unit);
    jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Other Office')", otherUnit);
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'designer','Designer')", role);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password)
        VALUES (?,?,?,'designer','Designer','unused','ACTIVE',false)
        """,
        actor,
        role,
        unit);
    jdbc.update(
        "INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password) VALUES(?,?,?,'outside1','Outside','unused','ACTIVE',false)",
        otherAccount,
        role,
        otherUnit);
    jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
    jdbc.update("INSERT INTO user_workflow_scopes VALUES (?,'ALL_WORKFLOWS')", actor);
    jdbc.update(
        """
        INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key IN
          ('workflow.create','workflow.read_config','workflow.edit_draft','workflow.publish','workflow.validate',
           'workflow.staffing_manage','workflow.admission_manage','letter.read','letter.create','letter.edit','letter.submit')
        """,
        role);
    var created = tx.execute(status -> definitions.create(actor, "Review"));
    UUID workflow = created.workflowId();
    UUID first = created.versionId();
    var recipients =
        tx.execute(
            status ->
                definitions.recipientChoices(
                    actor,
                    workflow,
                    first,
                    Set.of(actor, otherAccount),
                    new ListQuery(0, 10, "missing", ListQuery.Direction.ASC)));
    assertEquals(
        List.of(actor),
        recipients.items().stream().map(WorkflowDefinitions.RecipientIdentity::id).toList());
    assertEquals("designer", recipients.items().getFirst().username());
    // Blank search in selected-ID mode must not return unrelated in-scope accounts.
    var unavailable =
        tx.execute(
            status ->
                definitions.recipientChoices(
                    actor,
                    workflow,
                    first,
                    Set.of(otherAccount),
                    new ListQuery(0, 1, "", ListQuery.Direction.ASC)));
    assertTrue(unavailable.items().isEmpty());
    assertEquals(0, unavailable.totalItems());
    var query = new ListQuery(0, 1, "Designer", ListQuery.Direction.ASC);
    assertTrue(
        tx
            .execute(status -> definitions.staffingRoles(actor, workflow, first, query))
            .items()
            .stream()
            .anyMatch(item -> item.id().equals(role)));
    var candidates =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    query));
    assertEquals(
        List.of(actor),
        candidates.items().stream().map(WorkflowDefinitions.StaffingChoice::id).toList());
    var prospectiveRoles =
        tx.execute(
            status ->
                definitions.staffingRoles(
                    actor,
                    workflow,
                    first,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    query));
    assertEquals(2, prospectiveRoles.items().getFirst().eligibleCount());
    var prospectiveChoices =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    true,
                    null,
                    "all",
                    "name",
                    query));
    assertTrue(prospectiveChoices.items().getFirst().eligible());
    assertFalse(prospectiveChoices.items().getFirst().fullCapabilitiesVisible());
    var selected =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    true,
                    null,
                    "Office",
                    Set.of(actor),
                    "all",
                    "name",
                    new ListQuery(0, 100, null, ListQuery.Direction.ASC)));
    assertEquals(
        List.of(actor),
        selected.items().stream().map(WorkflowDefinitions.StaffingChoice::id).toList());
    var hidden =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    true,
                    null,
                    "Nonexistent",
                    Set.of(actor),
                    "all",
                    "name",
                    new ListQuery(0, 100, null, ListQuery.Direction.ASC)));
    assertTrue(hidden.items().isEmpty());
    UUID outsideUnit = UUID.randomUUID();
    UUID outside = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES (?,'Outside office')", outsideUnit);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password)
        VALUES (?,?,?,'outside-staff','Outside staff','unused','ACTIVE',false)
        """,
        outside,
        role,
        outsideUnit);
    var acrossUnits =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    true,
                    null,
                    null,
                    Set.of(outside),
                    "all",
                    "name",
                    new ListQuery(0, 100, null, ListQuery.Direction.ASC)));
    assertEquals(
        List.of(outside),
        acrossUnits.items().stream().map(WorkflowDefinitions.StaffingChoice::id).toList());
    assertTrue(acrossUnits.items().getFirst().eligible());
    assertFalse(acrossUnits.items().getFirst().fullCapabilitiesVisible());
    jdbc.update("UPDATE users SET account_status='DISABLED' WHERE id=?", outside);
    assertTrue(
        tx.execute(
                status ->
                    definitions.staffingChoices(
                        actor,
                        workflow,
                        first,
                        null,
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        true,
                        null,
                        null,
                        Set.of(outside),
                        "all",
                        "name",
                        new ListQuery(0, 100, null, ListQuery.Direction.ASC)))
            .items()
            .isEmpty());
    jdbc.update(
        "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.submit'",
        actor);
    assertTrue(
        tx.execute(
                status ->
                    definitions.staffingChoices(
                        actor,
                        workflow,
                        first,
                        null,
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        query))
            .items()
            .isEmpty());
    assertTrue(
        tx.execute(
                status ->
                    definitions.staffingChoices(
                        actor,
                        workflow,
                        first,
                        null,
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        true,
                        null,
                        "all",
                        "name",
                        query))
            .items()
            .isEmpty());
    jdbc.update(
        "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key='user.read'",
        role);
    jdbc.update("INSERT INTO role_operation_targets VALUES (?,'user.read',?)", role, role);
    var visibleIneligible =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    null,
                    role,
                    WorkflowGraph.Type.ENTRY,
                    Set.of(WorkflowGraph.Action.SUBMIT),
                    false,
                    true,
                    null,
                    null,
                    Set.of(actor),
                    "all",
                    "name",
                    new ListQuery(0, 100, null, ListQuery.Direction.ASC)));
    assertFalse(visibleIneligible.items().getFirst().eligible());
    assertTrue(visibleIneligible.items().getFirst().fullCapabilitiesVisible());
    assertTrue(
        visibleIneligible.items().getFirst().reasons().stream()
            .anyMatch(r -> r.contains("letter.submit")));
    jdbc.update(
        "DELETE FROM role_operation_targets WHERE role_id=? AND operation_key='user.read' AND target_role_id=?",
        role,
        role);
    jdbc.update(
        "DELETE FROM role_grants WHERE role_id=? AND permission_id=(SELECT id FROM permissions WHERE permission_key='user.read')",
        role);
    jdbc.update("DELETE FROM user_permission_overrides WHERE user_id=?", actor);
    UUID restrictedRole = UUID.randomUUID();
    UUID restricted = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO roles(id,role_key,display_name) VALUES (?,'restricted_test','Restricted')",
        restrictedRole);
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES (?,?,?,'restricted-test','Restricted','unused','ACTIVE',false)
        """,
        restricted,
        restrictedRole,
        unit);
    assertThrows(
        ContractProblem.class,
        () -> tx.execute(status -> definitions.staffingRoles(restricted, workflow, first, query)));
    assertThrows(
        ContractProblem.class,
        () ->
            tx.execute(
                status ->
                    definitions.staffingChoices(
                        restricted,
                        workflow,
                        first,
                        null,
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        query)));
    var invalidStaffing =
        tx.execute(status -> definitions.preview(actor, workflow, definition(role, restricted)));
    assertFalse(invalidStaffing.valid());
    var staffingProblem = invalidStaffing.diagnostics().getFirst();
    assertEquals("INELIGIBLE_OCCUPANT", staffingProblem.code());
    assertEquals("entry", staffingProblem.references().get("checkpoint"));
    assertEquals("STAFFING", staffingProblem.targets().getFirst().type());
    assertEquals("entry", staffingProblem.targets().getFirst().key());
    assertFalse(
        new tools.jackson.databind.json.JsonMapper()
            .writeValueAsString(staffingProblem)
            .contains("\"references\""));
    assertEquals(restricted.toString(), staffingProblem.references().get("occupantId"));
    assertEquals(
        "The selected account is unavailable for this assignment.", staffingProblem.explanation());
    jdbc.update(
        "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key='user.read'",
        role);
    jdbc.update(
        "INSERT INTO role_operation_targets VALUES (?,'user.read',?)", role, restrictedRole);
    var visibleProblem =
        tx.execute(status -> definitions.preview(actor, workflow, definition(role, restricted)))
            .diagnostics()
            .getFirst();
    assertTrue(visibleProblem.explanation().contains("required role does not match"));
    var validDefinition = definition(role, actor);
    var badNodes =
        new WorkflowDefinitions.Definition(
            java.util.Arrays.asList(null, null),
            List.of(),
            List.of(),
            validDefinition.historyPolicy(),
            validDefinition.resubmissionPolicy());
    var badPreview = tx.execute(status -> definitions.preview(actor, workflow, badNodes));
    assertEquals(2, badPreview.diagnostics().size());
    assertEquals("nodes[0]", badPreview.diagnostics().getFirst().targets().getFirst().key());
    assertEquals("nodes[1]", badPreview.diagnostics().getLast().targets().getFirst().key());
    var incompleteWorkflow = tx.execute(status -> definitions.create(actor, "Incomplete draft"));
    UUID incomplete = incompleteWorkflow.versionId();
    var incompleteNodes =
        validDefinition.nodes().stream()
            .map(
                n ->
                    n.checkpoint().type() == WorkflowGraph.Type.ENTRY
                        ? new WorkflowDefinitions.Node(
                            n.checkpoint(),
                            n.label(),
                            null,
                            n.editingEnabled(),
                            n.referenceMode(),
                            n.acknowledgementMode(),
                            n.recipientSelector(),
                            Set.of())
                        : n)
            .toList();
    var incompleteDefinition =
        new WorkflowDefinitions.Definition(
            incompleteNodes,
            validDefinition.edges(),
            validDefinition.primaryRoutes(),
            validDefinition.historyPolicy(),
            validDefinition.resubmissionPolicy());
    assertEquals(
        Long.valueOf(1L),
        tx.execute(
            status ->
                definitions.replaceDraft(
                    actor,
                    incompleteWorkflow.workflowId(),
                    incomplete,
                    0,
                    incompleteDefinition,
                    null)));
    var reopened =
        tx.execute(
                status ->
                    definitions.definition(actor, incompleteWorkflow.workflowId(), incomplete))
            .definition();
    assertEquals(incompleteNodes.size(), reopened.nodes().size());
    assertNull(
        reopened.nodes().stream()
            .filter(n -> n.checkpoint().key().equals("entry"))
            .findFirst()
            .orElseThrow()
            .requiredRoleId());
    assertThrows(
        ContractProblem.class,
        () ->
            tx.execute(
                status ->
                    definitions.publish(
                        actor, incompleteWorkflow.workflowId(), incomplete, 0, 1, null)));
    var noPrimary =
        new WorkflowDefinitions.Definition(
            validDefinition.nodes(),
            List.of(),
            List.of(),
            validDefinition.historyPolicy(),
            validDefinition.resubmissionPolicy());
    var invalidRoute = tx.execute(status -> definitions.preview(actor, workflow, noPrimary));
    assertFalse(invalidRoute.valid());
    assertEquals("MISSING_PRIMARY", invalidRoute.diagnostics().getFirst().code());
    assertEquals("entry", invalidRoute.diagnostics().getFirst().references().get("checkpoint"));
    assertEquals("SIGNAL", invalidRoute.diagnostics().getFirst().targets().getFirst().type());
    assertEquals("SUBMITTED", invalidRoute.diagnostics().getFirst().references().get("signal"));
    tx.execute(
        status ->
            definitions.replaceDraft(actor, workflow, first, 0, definition(role, actor), null));
    tx.execute(status -> definitions.publish(actor, workflow, first, 0, 1, null));
    var firstDetail = tx.execute(status -> definitions.definition(actor, workflow, first));
    assertEquals("Review", firstDetail.workflowName());
    assertEquals(1, firstDetail.workflowVersion());
    var entryLabels = firstDetail.staffingLabels().get("entry");
    assertEquals(role, entryLabels.roleId());
    assertTrue(entryLabels.coverageRequired());
    assertEquals("Designer", entryLabels.roleName());
    assertEquals(
        List.of(new WorkflowDefinitions.AssignedOccupant(actor, "Designer", true)),
        entryLabels.occupants());
    // This read is scoped to actual persisted assignments, not the eligible directory.
    assertTrue(entryLabels.occupants().stream().noneMatch(item -> item.id().equals(restricted)));
    assertThrows(
        ContractProblem.class,
        () -> tx.execute(status -> definitions.definition(restricted, workflow, first)));
    jdbc.update(
        "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.submit'",
        actor);
    try {
      var retained = tx.execute(status -> definitions.definition(actor, workflow, first));
      assertEquals(
          List.of(new WorkflowDefinitions.AssignedOccupant(actor, "Designer", false)),
          retained.staffingLabels().get("entry").occupants());
    } finally {
      jdbc.update("DELETE FROM user_permission_overrides WHERE user_id=?", actor);
    }
    var publishedChoices =
        tx.execute(
            status ->
                definitions.staffingChoices(
                    actor,
                    workflow,
                    first,
                    firstDetail.checkpointIds().get("entry"),
                    restrictedRole,
                    WorkflowGraph.Type.PASSIVE_DELIVERY,
                    Set.of(),
                    false,
                    query));
    assertEquals(
        List.of(actor),
        publishedChoices.items().stream().map(WorkflowDefinitions.StaffingChoice::id).toList());
    assertThrows(
        ContractProblem.class,
        () ->
            tx.execute(
                status ->
                    definitions.staffingChoices(
                        actor,
                        workflow,
                        first,
                        UUID.randomUUID(),
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        query)));
    jdbc.update(
        "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key IN ('workflow.edit_draft','workflow.staffing_manage')",
        restrictedRole);
    assertThrows(
        ContractProblem.class,
        () ->
            tx.execute(
                status ->
                    definitions.staffingChoices(
                        restricted,
                        workflow,
                        first,
                        firstDetail.checkpointIds().get("entry"),
                        role,
                        WorkflowGraph.Type.ENTRY,
                        Set.of(WorkflowGraph.Action.SUBMIT),
                        false,
                        query)));
    UUID system = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,account_status,
          must_change_password,principal_kind)
        VALUES (?,'system','System','unused','ACTIVE',false,'SUPER_USER')
        """,
        system);
    var configuration =
        new IdentityConfigurationService(
            jdbc,
            new AuthorizationGuard(jdbc),
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            new WorkflowIntegrityValidator(jdbc),
            new AuditWriter(jdbc));
    var reduced =
        new java.util.HashSet<>(
            jdbc.queryForList(
                "SELECT p.permission_key FROM role_grants g JOIN permissions p ON p.id=g.permission_id WHERE g.role_id=? AND p.ordinary_capability",
                String.class,
                role));
    reduced.remove("letter.submit");
    assertEquals(
        "WORKFLOW_INTEGRITY_CONFLICT",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.executeWithoutResult(
                        status ->
                            configuration.changeRolePermissions(
                                system, role, 0, reduced, "Change")))
            .code());
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM role_grants g JOIN permissions p ON p.id=g.permission_id WHERE g.role_id=? AND p.permission_key='letter.submit'",
            Integer.class,
            role));
    jdbc.update(
        "INSERT INTO reason_policy_overrides(operation_key,mode) VALUES ('workflow.edit_draft','REQUIRED')");
    assertEquals(
        "REASON_POLICY_MISMATCH",
        assertThrows(
                ContractProblem.class,
                () -> tx.execute(status -> definitions.createDraft(actor, workflow, first, null)))
            .code());
    UUID second =
        tx.execute(status -> definitions.createDraft(actor, workflow, first, "New draft"));
    jdbc.update("DELETE FROM reason_policy_overrides WHERE operation_key='workflow.edit_draft'");
    var error =
        assertThrows(
            ContractProblem.class,
            () -> tx.execute(status -> definitions.publish(actor, workflow, second, 1, 0, null)));
    assertEquals("MISSING_COVERAGE", error.code());
    assertEquals(
        first,
        jdbc.queryForObject(
            "SELECT current_version_id FROM workflows WHERE id=?", UUID.class, workflow));
    tx.execute(
        status ->
            definitions.replaceDraft(actor, workflow, second, 0, definition(role, actor), null));
    tx.execute(status -> definitions.publish(actor, workflow, second, 1, 1, null));
    assertEquals(
        second,
        jdbc.queryForObject(
            "SELECT current_version_id FROM workflows WHERE id=?", UUID.class, workflow));
    assertEquals(
        "PUBLISHED",
        jdbc.queryForObject(
            "SELECT lifecycle FROM workflow_versions WHERE id=?", String.class, first));
    var immutable =
        assertThrows(
            ContractProblem.class,
            () ->
                tx.execute(
                    status ->
                        definitions.replaceDraft(
                            actor, workflow, first, 2, definition(role, actor), null)));
    assertEquals("VERSION_IMMUTABLE", immutable.code());
    var detail = tx.execute(status -> definitions.definition(actor, workflow, second));
    UUID entry = detail.checkpointIds().get("entry");
    UUID end = detail.checkpointIds().get("end");
    UUID replacement = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,
          account_status,must_change_password)
        VALUES (?,?,?,'replacement','Replacement','unused','ACTIVE',false)
        """,
        replacement,
        role,
        unit);
    var replace =
        new WorkflowDefinitions.StaffingTarget(workflow, second, entry, 2L, Set.of(replacement));
    var invalid = new WorkflowDefinitions.StaffingTarget(workflow, second, end, 2L, Set.of());
    assertThrows(
        ContractProblem.class,
        () ->
            tx.execute(
                status ->
                    definitions.replaceStaffing(actor, List.of(replace, invalid), "handover")));
    assertEquals(
        actor,
        jdbc.queryForObject(
            "SELECT user_id FROM workflow_staffing WHERE checkpoint_id=? AND ended_at IS NULL",
            UUID.class,
            entry));
    tx.execute(status -> definitions.replaceStaffing(actor, List.of(replace), "handover"));
    assertEquals(
        replacement,
        jdbc.queryForObject(
            "SELECT user_id FROM workflow_staffing WHERE checkpoint_id=? AND ended_at IS NULL",
            UUID.class,
            entry));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_staffing WHERE checkpoint_id=? AND ended_at IS NOT NULL",
            Integer.class,
            entry));
    var empty = new WorkflowDefinitions.StaffingTarget(workflow, second, entry, 3L, Set.of());
    assertEquals(
        "MISSING_COVERAGE",
        assertThrows(
                ContractProblem.class,
                () ->
                    tx.execute(
                        status -> definitions.replaceStaffing(actor, List.of(empty), "handover")))
            .code());
    long closed = tx.execute(status -> definitions.admission(actor, workflow, 2, false, "Drain"));
    assertEquals(
        "DRAINING",
        jdbc.queryForObject("SELECT mode FROM workflows WHERE id=?", String.class, workflow));
    long opened =
        tx.execute(status -> definitions.admission(actor, workflow, closed, true, "Reopen"));
    assertEquals(4, opened);
    assertEntrySubmissionResolvesOnce(jdbc, tx, source, workflow, entry, replacement);
  }

  private static void assertEntrySubmissionResolvesOnce(
      JdbcTemplate jdbc,
      TransactionTemplate tx,
      DriverManagerDataSource source,
      UUID workflow,
      UUID entry,
      UUID user) {
    var guard = new AuthorizationGuard(jdbc);
    var properties =
        new FoundationProperties(
            null, null, new FoundationProperties.Limits(1024, 4096, 10, 52428800), null, List.of());
    var letters =
        new LetterService(
            jdbc,
            guard,
            org.mockito.Mockito.mock(MediaFiles.class),
            properties,
            new DataSourceTransactionManager(source));
    var actions =
        new GraphLetterActions(
            jdbc,
            guard,
            new AccountAuthorityReader(jdbc),
            new ReasonPolicyService(jdbc),
            letters,
            new GraphExecution(jdbc),
            new AuditWriter(jdbc));
    var actor = new LetterService.Actor(user, 0);
    var content = new LetterService.Content("Title", "Body", List.of());

    assertEquals(
        List.of(new GraphLetterActions.Entry(entry, "Submit", true)),
        tx.execute(status -> actions.entries(actor, workflow)));
    var draft = tx.execute(status -> actions.createDraft(actor, workflow, content));
    tx.execute(status -> actions.saveDraft(actor, draft.id(), 0, content));
    assertThrows(
        com.oas.server.media.MediaProblem.class,
        () -> tx.execute(status -> actions.submit(actor, draft.id(), 0, null, null)));
    var result = tx.execute(status -> actions.submit(actor, draft.id(), 1, null, null));
    assertNull(result.taskId());
    assertEquals("NEUTRAL", result.state());
    assertThrows(
        com.oas.server.media.MediaProblem.class,
        () -> tx.execute(status -> actions.submit(actor, draft.id(), 1, null, null)));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM review_actions WHERE instance_id=?",
            Integer.class,
            result.instanceId()));
    assertEquals(
        "NEUTRAL",
        jdbc.queryForObject(
            "SELECT final_outcome FROM letters WHERE id=?", String.class, draft.id()));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM letter_drafts WHERE letter_id=?", Integer.class, draft.id()));
  }

  private static WorkflowDefinitions.Definition definition(UUID role, UUID actor) {
    var submit = WorkflowGraph.Signal.SUBMITTED;
    return new WorkflowDefinitions.Definition(
        List.of(
            new WorkflowDefinitions.Node(
                new WorkflowGraph.Checkpoint(
                    "entry", WorkflowGraph.Type.ENTRY, Set.of(WorkflowGraph.Action.SUBMIT), 0),
                "Submit",
                role,
                false,
                null,
                null,
                null,
                Set.of(actor)),
            new WorkflowDefinitions.Node(
                new WorkflowGraph.Checkpoint("end", WorkflowGraph.Type.END, Set.of(), 0),
                "Finish",
                null,
                false,
                null,
                null,
                null,
                Set.of())),
        List.of(new WorkflowGraph.Edge("finish", "entry", "end", Set.of(submit))),
        List.of(
            new WorkflowDefinitions.Primary(new WorkflowGraph.RouteKey("entry", submit), "finish")),
        WorkflowDefinitions.HistoryPolicy.PARTICIPANT_REVISIONS,
        WorkflowDefinitions.ResubmissionPolicy.CURRENT);
  }
}
