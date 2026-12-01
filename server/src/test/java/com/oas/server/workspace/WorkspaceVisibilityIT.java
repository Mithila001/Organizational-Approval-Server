package com.oas.server.workspace;

import static com.oas.server.workflow.definition.WorkflowGraph.Action.*;
import static com.oas.server.workflow.definition.WorkflowGraph.Type.*;
import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ListQuery;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.workflow.WorkflowCatalogue;
import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowGraph.*;
import com.oas.server.workflow.execution.GraphDelivery;
import com.oas.server.workflow.execution.GraphExecution;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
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
class WorkspaceVisibilityIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");
  private static final ListQuery ALL = new ListQuery(0, 100, null, ListQuery.Direction.ASC);

  @Test
  void defaultWorkflowIsPersonalAndClearedAfterAccessIsLost() {
    var f = new Fixture();
    var created = f.tx(() -> f.definitions.create(f.creator.id(), "Default workspace"));
    UUID workflow = created.workflowId();
    f.publish(workflow, created.versionId());
    assertEquals(null, f.tx(() -> f.reader.defaultWorkflow(f.reviewer)).defaultWorkflowId());
    assertEquals(
        workflow,
        f.tx(() -> f.reader.setDefaultWorkflow(f.reviewer, workflow)).defaultWorkflowId());
    assertEquals(workflow, f.tx(() -> f.reader.defaultWorkflow(f.reviewer)).defaultWorkflowId());
    assertEquals(null, f.tx(() -> f.reader.defaultWorkflow(f.creator)).defaultWorkflowId());
    assertThrows(
        com.oas.server.common.ContractProblem.class,
        () -> f.tx(() -> f.reader.setDefaultWorkflow(f.managerOnly, workflow)));
    assertEquals(null, f.tx(() -> f.reader.setDefaultWorkflow(f.reviewer, null)).defaultWorkflowId());
    f.tx(() -> f.reader.setDefaultWorkflow(f.reviewer, workflow));
    f.jdbc.update("UPDATE workflows SET suspended_at=clock_timestamp() WHERE id=?", workflow);
    assertEquals(workflow, f.tx(() -> f.reader.defaultWorkflow(f.reviewer)).defaultWorkflowId());
    f.jdbc.update("DELETE FROM workflow_staffing WHERE user_id=?", f.reviewer.id());
    assertEquals(null, f.tx(() -> f.reader.defaultWorkflow(f.reviewer)).defaultWorkflowId());
    assertEquals(null, f.jdbc.queryForObject(
        "SELECT default_workflow_id FROM users WHERE id=?", UUID.class, f.reviewer.id()));
  }

  @Test
  void scopesUnifiedResponsibilitiesPinnedReceiptsAndHistoryBeforeSearchCountAndPagination() {
    var f = new Fixture();
    var created = f.tx(() -> f.definitions.create(f.creator.id(), "Approval workspace"));
    UUID workflow = created.workflowId(), firstVersion = created.versionId();
    f.publish(workflow, firstVersion);
    assertEquals(1, f.tx(() -> f.reader.workspaces(f.reviewer, ALL, "name")).totalItems());
    assertFalse(
        f.tx(() -> f.reader.workspaces(f.reviewer, ALL, "name")).items().getFirst().historyOnly());
    assertEquals(
        0,
        f.tx(() -> f.reader.workspaces(f.managerOnly, ALL, "name")).totalItems(),
        "Management scope is not personal membership");
    UUID hiddenWorkflow =
        f.tx(() -> f.definitions.create(f.creator.id(), "Hidden catalogue identity")).workflowId();
    assertEquals(2, f.tx(() -> f.catalogue.list(f.managerOnly.id(), 0, ALL, "name")).totalItems());
    assertEquals(
        0,
        f.tx(() -> f.catalogue.list(f.reviewer.id(), 0, ALL, "name")).totalItems(),
        "Personal staffing is not administrative workflow scope");
    f.jdbc.update(
        "INSERT INTO user_workflow_scopes VALUES (?,'SELECTED_WORKFLOWS')", f.reviewer.id());
    f.jdbc.update(
        "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES (?,?)",
        f.reviewer.id(),
        workflow);
    assertEquals(
        workflow,
        f.tx(() -> f.catalogue.list(f.reviewer.id(), 0, ALL, "name")).items().getFirst().id());
    assertEquals(
        0,
        f.tx(
                () ->
                    f.catalogue.list(
                        f.reviewer.id(),
                        0,
                        new ListQuery(0, 1, "Hidden catalogue", ListQuery.Direction.ASC),
                        "createdAt"))
            .totalItems());
    var managementPage =
        f.tx(
            () ->
                f.catalogue.list(
                    f.managerOnly.id(),
                    0,
                    new ListQuery(1, 1, null, ListQuery.Direction.ASC),
                    "name"));
    assertEquals(2, managementPage.totalItems());
    assertEquals(hiddenWorkflow, managementPage.items().getFirst().id());
    assertEquals(2, f.tx(() -> f.catalogue.list(f.system, 0, ALL, "name")).totalItems());
    f.jdbc.update(
        "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='workflow.read_config'",
        f.reviewer.id());
    assertThrows(
        SecurityException.class,
        () -> f.tx(() -> f.catalogue.list(f.reviewer.id(), 0, ALL, "name")));
    f.jdbc.update("DELETE FROM user_permission_overrides WHERE user_id=?", f.reviewer.id());
    assertThrows(
        SecurityException.class,
        () -> f.tx(() -> f.catalogue.list(f.managerOnly.id(), 99, ALL, "name")));

    var first =
        f.tx(
            () ->
                f.actions.createDraft(
                    f.creator, workflow, new Content("Original visible", "first body", List.of())));
    var submitted = f.tx(() -> f.actions.submit(f.creator, first.id(), 0, null, null));
    f.delivery.deliverPending();
    var retained =
        f.tx(
            () ->
                f.actions.createDraft(
                    f.creator, workflow, new Content("Retained draft", "draft", List.of())));
    var mixed = f.tx(() -> f.reader.queue(f.creator, workflow, null, null, ALL, "createdAt"));
    assertEquals(3, mixed.totalItems());
    assertEquals(
        Set.of(
            WorkspaceReader.Kind.DRAFT,
            WorkspaceReader.Kind.HUMAN_TASK,
            WorkspaceReader.Kind.ACKNOWLEDGEMENT),
        new HashSet<>(mixed.items().stream().map(WorkspaceReader.Work::kind).toList()));
    assertEquals(3, mixed.items().stream().map(WorkspaceReader.Work::id).distinct().count());
    assertEquals(
        submitted.taskId(),
        mixed.items().stream()
            .filter(w -> w.kind() == WorkspaceReader.Kind.HUMAN_TASK)
            .findFirst()
            .orElseThrow()
            .id());
    assertEquals(
        submitted.taskId(),
        f.tx(() -> f.reader.queue(f.reviewer, workflow, null, null, ALL, "createdAt"))
            .items()
            .getFirst()
            .id());
    var counts = f.tx(() -> f.reader.counts(f.creator, workflow, null, null, ALL));
    assertEquals(new WorkspaceReader.Counts(3, 1, 1, 1), counts);
    var search = new ListQuery(0, 10, "Original", ListQuery.Direction.ASC);
    assertEquals(
        1,
        f.tx(() -> f.reader.queue(f.creator, workflow, null, null, search, "title")).totalItems());
    assertEquals(1, f.tx(() -> f.reader.counts(f.creator, workflow, null, null, search)).total());
    Set<UUID> paged = new HashSet<>();
    for (int page = 0; page < 3; page++) {
      var query = new ListQuery(page, 1, null, ListQuery.Direction.ASC);
      var result = f.tx(() -> f.reader.queue(f.creator, workflow, null, null, query, "createdAt"));
      assertEquals(3, result.totalItems());
      assertTrue(paged.add(result.items().getFirst().id()));
    }

    var metadataWorkspace =
        f.tx(() -> f.reader.workspaces(f.notificationOnly, ALL, "name")).items().getFirst();
    assertFalse(metadataWorkspace.hasDocumentAccess());
    assertNull(metadataWorkspace.lettersUrl());
    var metadataAck =
        f.tx(() -> f.reader.queue(f.notificationOnly, workflow, null, null, ALL, "createdAt"))
            .items()
            .getFirst();
    assertEquals(WorkspaceReader.Kind.ACKNOWLEDGEMENT, metadataAck.kind());
    assertNull(metadataAck.letterId());
    assertNull(metadataAck.title());
    assertNull(metadataAck.deliveryId());
    assertNull(metadataAck.detailUrl());
    assertNull(metadataAck.visibleRevisionId());
    assertEquals(
        0,
        f.tx(() -> f.reader.queue(f.notificationOnly, workflow, null, null, search, "title"))
            .totalItems());
    assertThrows(MediaProblem.class, () -> f.letters.get(f.notificationOnly, first.id()));
    f.tx(
        () -> {
          f.delivery.acknowledge(f.notificationOnly.id(), 0, metadataAck.id(), null);
          return null;
        });
    assertEquals(
        0, f.tx(() -> f.reader.counts(f.notificationOnly, workflow, null, null, ALL)).total());
    assertTrue(
        f.tx(() -> f.reader.workspaces(f.notificationOnly, ALL, "name"))
            .items()
            .getFirst()
            .historyOnly());

    long suspended =
        f.tx(
            () ->
                f.definitions.suspend(
                    f.creator.id(),
                    workflow,
                    null,
                    f.identityVersion(workflow),
                    true,
                    "Pause work"));
    var blocked =
        f.tx(
                () ->
                    f.reader.queue(
                        f.creator,
                        workflow,
                        WorkspaceReader.Kind.HUMAN_TASK,
                        null,
                        ALL,
                        "createdAt"))
            .items()
            .getFirst();
    assertEquals(WorkspaceReader.Availability.WORKFLOW_SUSPENDED, blocked.availability());
    assertTrue(blocked.allowedActions().isEmpty());
    assertEquals(
        2,
        f.tx(
                () ->
                    f.reader.counts(
                        f.creator,
                        workflow,
                        null,
                        WorkspaceReader.Availability.WORKFLOW_SUSPENDED,
                        ALL))
            .total());
    f.tx(
        () ->
            f.definitions.suspend(f.creator.id(), workflow, null, suspended, false, "Resume work"));
    // Deliberately corrupt coverage as an emergency-loss fixture; retained drafts must remain
    // visible.
    f.jdbc.update("UPDATE users SET account_status='DISABLED' WHERE id=?", f.childReviewer.id());
    assertEquals(
        WorkspaceReader.Availability.COVERAGE_UNAVAILABLE,
        f.tx(
                () ->
                    f.reader.queue(
                        f.creator, workflow, WorkspaceReader.Kind.DRAFT, null, ALL, "createdAt"))
            .items()
            .getFirst()
            .availability());
    f.jdbc.update("UPDATE users SET account_status='ACTIVE' WHERE id=?", f.childReviewer.id());

    UUID secondVersion =
        f.tx(() -> f.definitions.createDraft(f.creator.id(), workflow, null, null));
    f.publish(workflow, secondVersion);
    var current =
        f.tx(
            () ->
                f.actions.createDraft(
                    f.creator, workflow, new Content("Current version", "new version", List.of())));
    f.tx(() -> f.actions.submit(f.creator, current.id(), 0, null, null));
    var draining = f.tx(() -> f.reader.queue(f.reviewer, workflow, null, null, ALL, "createdAt"));
    assertEquals(
        Set.of(firstVersion, secondVersion),
        new HashSet<>(draining.items().stream().map(WorkspaceReader.Work::versionId).toList()));
    assertEquals(1, f.tx(() -> f.reader.workspaces(f.reviewer, ALL, "name")).totalItems());

    UUID fixedReceipt =
        f.tx(() -> f.reader.deliveries(f.snapshot, first.id(), ALL, "deliveredAt"))
            .items()
            .getFirst()
            .id();
    f.tx(
        () ->
            f.actions.act(
                f.reviewer,
                first.id(),
                submitted.taskId(),
                submitted.revisionId(),
                APPROVE,
                new Content("Later confidential title", "later private body", List.of()),
                null));
    var hiddenSearch = new ListQuery(0, 10, "confidential", ListQuery.Direction.ASC);
    assertEquals(
        0,
        f.tx(
                () ->
                    f.reader.letters(
                        f.snapshot, workflow, null, null, null, null, hiddenSearch, "title"))
            .totalItems());
    assertEquals(
        "Original visible",
        f.tx(() -> f.reader.letters(f.snapshot, workflow, null, null, null, null, ALL, "title"))
            .items()
            .getFirst()
            .title());
    assertEquals(
        "Original visible",
        f.tx(
                () ->
                    f.reader.queue(
                        f.snapshot,
                        workflow,
                        WorkspaceReader.Kind.ACKNOWLEDGEMENT,
                        null,
                        ALL,
                        "title"))
            .items()
            .getFirst()
            .title());
    assertEquals(
        0, f.tx(() -> f.reader.counts(f.snapshot, workflow, null, null, hiddenSearch)).total());
    UUID child =
        f.jdbc.queryForObject(
            "SELECT id FROM letters WHERE source_letter_id=? AND creation_kind='SYSTEM_DERIVED'",
            UUID.class,
            first.id());
    assertThrows(MediaProblem.class, () -> f.letters.get(f.creator, child));
    assertFalse(
        f
            .tx(
                () ->
                    f.reader.letters(
                        f.creator,
                        workflow,
                        WorkspaceReader.Relationship.created,
                        null,
                        null,
                        null,
                        ALL,
                        "title"))
            .items()
            .stream()
            .anyMatch(l -> l.id().equals(child)),
        "Copied author attribution cannot grant a child Letter");
    assertTrue(
        f.tx(() -> f.reader.queue(f.childReviewer, workflow, null, null, ALL, "createdAt"))
            .items()
            .getFirst()
            .inherited());

    f.delivery.deliverPending(); // Also delivers a separate LIVE reference to the fixed recipient.
    assertEquals(
        1,
        f.tx(
                () ->
                    f.reader.letters(
                        f.snapshot, workflow, null, null, null, null, hiddenSearch, "title"))
            .totalItems());
    var fixed = f.tx(() -> f.reader.delivery(f.snapshot, first.id(), fixedReceipt));
    assertEquals("Original visible", fixed.content().title());
    assertEquals(workflow, fixed.delivery().workflowId());
    assertEquals(submitted.revisionId(), fixed.delivery().visibleRevisionId());
    assertEquals("ACTIVE", fixed.delivery().deliveredState());
    assertTrue(
        f.tx(() -> f.reader.history(f.snapshot, first.id(), ALL)).items().stream()
            .allMatch(e -> e.event().equals("DELIVERED") || e.event().equals("ACKNOWLEDGED")));
    f.removeReviewer(workflow, firstVersion);
    f.removeReviewer(workflow, secondVersion);
    var historyOnly = f.tx(() -> f.reader.workspaces(f.reviewer, ALL, "name")).items().getFirst();
    assertTrue(historyOnly.historyOnly());
    assertTrue(historyOnly.hasDocumentAccess());
    assertEquals(0, historyOnly.outstandingResponsibilities());
    assertEquals(
        1,
        f.tx(
                () ->
                    f.reader.letters(
                        f.reviewer,
                        workflow,
                        WorkspaceReader.Relationship.reviewed,
                        null,
                        null,
                        null,
                        ALL,
                        "title"))
            .totalItems());
    assertEquals(
        retained.id(),
        f.tx(
                () ->
                    f.reader.queue(
                        f.creator, workflow, WorkspaceReader.Kind.DRAFT, null, ALL, "createdAt"))
            .items()
            .getFirst()
            .letterId());
    f.jdbc.update(
        "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.read'",
        f.reviewer.id());
    assertEquals(0, f.tx(() -> f.reader.workspaces(f.reviewer, ALL, "name")).totalItems());
    assertThrows(
        SecurityException.class,
        () -> f.tx(() -> f.reader.workspaces(new Actor(f.creator.id(), 99), ALL, "name")));
  }

  private static final class Fixture {
    final JdbcTemplate jdbc;
    final TransactionTemplate transaction;
    final AuthorizationGuard guard;
    final WorkflowDefinitions definitions;
    final LetterService letters;
    final GraphLetterActions actions;
    final GraphDelivery delivery;
    final WorkspaceReader reader;
    final WorkflowCatalogue catalogue;
    final UUID unit = UUID.randomUUID(), role = UUID.randomUUID(), system = UUID.randomUUID();
    final Actor creator, reviewer, childReviewer, snapshot, live, notificationOnly, managerOnly;

    Fixture() {
      var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
      Flyway.configure().dataSource(source).load().migrate();
      jdbc = new JdbcTemplate(source);
      var manager = new DataSourceTransactionManager(source);
      transaction = new TransactionTemplate(manager);
      guard = new AuthorizationGuard(jdbc);
      var authority = new AccountAuthorityReader(jdbc);
      var reason = new ReasonPolicyService(jdbc);
      var audit = new AuditWriter(jdbc);
      definitions = new WorkflowDefinitions(jdbc, guard, authority, reason, audit);
      var execution = new GraphExecution(jdbc);
      letters =
          new LetterService(
              jdbc,
              guard,
              org.mockito.Mockito.mock(MediaFiles.class),
              new FoundationProperties(
                  null,
                  null,
                  new FoundationProperties.Limits(1024, 4096, 10, 52428800),
                  null,
                  List.of()),
              manager);
      actions = new GraphLetterActions(jdbc, guard, authority, reason, letters, execution, audit);
      delivery = new GraphDelivery(jdbc, guard, execution, authority, manager);
      reader = new WorkspaceReader(jdbc, guard, letters);
      catalogue = new WorkflowCatalogue(jdbc, guard);
      jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Office')", unit);
      jdbc.update("INSERT INTO roles(id,role_key,display_name) VALUES (?,'STAFF','Staff')", role);
      jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
      jdbc.update(
          """
          INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
          VALUES (?,'system','System','unused','ACTIVE',false,'SUPER_USER')
          """,
          system);

      creator = user("creator");
      reviewer = user("reviewer");
      childReviewer = user("child");
      snapshot = user("snapshot");
      live = user("live");
      notificationOnly = user("notification");
      managerOnly = user("manager");
      jdbc.update(
          "INSERT INTO user_workflow_scopes VALUES (?,'ALL_WORKFLOWS'),(?,'ALL_WORKFLOWS')",
          creator.id(),
          managerOnly.id());
      jdbc.update(
          """
          INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key IN
            ('workflow.create','workflow.edit_draft','workflow.publish','workflow.read_config',
            'workflow.staffing_manage','workflow.suspend_resume','letter.read','letter.create',
            'letter.submit','letter.edit','letter.delete_draft','letter.approve','letter.acknowledge')
          """,
          role);
      jdbc.update(
          "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.read'",
          notificationOnly.id());
    }

    <T> T tx(Supplier<T> action) {
      return transaction.execute(s -> action.get());
    }

    long identityVersion(UUID id) {
      return jdbc.queryForObject("SELECT version FROM workflows WHERE id=?", Long.class, id);
    }

    Actor user(String name) {
      UUID id = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
          VALUES (?,?,?,?,?,'unused','ACTIVE',false)
          """,
          id,
          role,
          unit,
          name,
          name);
      return new Actor(id, 0);
    }

    void publish(UUID workflow, UUID version) {
      tx(() -> definitions.replaceDraft(creator.id(), workflow, version, 0, definition(), null));
      tx(
          () ->
              definitions.publish(
                  creator.id(), workflow, version, identityVersion(workflow), 1, null));
    }

    void removeReviewer(UUID workflow, UUID version) {
      UUID checkpoint =
          jdbc.queryForObject(
              "SELECT id FROM workflow_checkpoints WHERE version_id=? AND client_key='review'",
              UUID.class,
              version);
      long expected =
          jdbc.queryForObject(
              "SELECT version FROM workflow_versions WHERE id=?", Long.class, version);
      tx(
          () ->
              definitions.replaceStaffing(
                  creator.id(),
                  List.of(
                      new WorkflowDefinitions.StaffingTarget(
                          workflow, version, checkpoint, expected, Set.of(creator.id()))),
                  "Remove completed participant"));
    }

    WorkflowDefinitions.Definition definition() {
      return new WorkflowDefinitions.Definition(
          List.of(
              node("entry", ENTRY, Set.of(SUBMIT), false, Set.of(creator.id())),
              node("review", HUMAN, Set.of(APPROVE), true, Set.of(creator.id(), reviewer.id())),
              node("child", HUMAN, Set.of(APPROVE), false, Set.of(childReviewer.id())),
              node("end", END, Set.of(), false, Set.of()),
              passive(
                  "snapshot",
                  WorkflowDefinitions.ReferenceMode.SNAPSHOT,
                  WorkflowDefinitions.AcknowledgementMode.PERSONAL,
                  snapshot.id()),
              passive(
                  "live",
                  WorkflowDefinitions.ReferenceMode.LIVE,
                  WorkflowDefinitions.AcknowledgementMode.INFORMATIONAL,
                  live.id()),
              notification(
                  "metadata",
                  null,
                  WorkflowDefinitions.AcknowledgementMode.PERSONAL,
                  Set.of(creator.id(), notificationOnly.id())),
              notification(
                  "laterLive",
                  WorkflowDefinitions.ReferenceMode.LIVE,
                  WorkflowDefinitions.AcknowledgementMode.INFORMATIONAL,
                  Set.of(snapshot.id()))),
          List.of(
              edge("review", "entry", "review", SUBMIT),
              edge("snapshot", "entry", "snapshot", SUBMIT),
              edge("live", "entry", "live", SUBMIT),
              edge("metadata", "entry", "metadata", SUBMIT),
              edge("approved", "review", "end", APPROVE),
              edge("child", "review", "child", APPROVE),
              edge("laterLive", "review", "laterLive", APPROVE),
              edge("finishChild", "child", "end", APPROVE)),
          List.of(
              primary("entry", SUBMIT, "review"),
              primary("review", APPROVE, "approved"),
              primary("child", APPROVE, "finishChild")),
          WorkflowDefinitions.HistoryPolicy.PARTICIPANT_REVISIONS,
          WorkflowDefinitions.ResubmissionPolicy.CURRENT);
    }

    WorkflowDefinitions.Node node(
        String key, Type type, Set<Action> actions, boolean editing, Set<UUID> users) {
      return new WorkflowDefinitions.Node(
          new Checkpoint(key, type, actions, 0),
          key,
          type == END ? null : role,
          editing,
          null,
          null,
          null,
          users);
    }

    WorkflowDefinitions.Node passive(
        String key,
        WorkflowDefinitions.ReferenceMode mode,
        WorkflowDefinitions.AcknowledgementMode acknowledgement,
        UUID user) {
      return new WorkflowDefinitions.Node(
          new Checkpoint(key, PASSIVE_DELIVERY, Set.of(), 1),
          key,
          role,
          false,
          mode,
          acknowledgement,
          null,
          Set.of(user));
    }

    WorkflowDefinitions.Node notification(
        String key,
        WorkflowDefinitions.ReferenceMode mode,
        WorkflowDefinitions.AcknowledgementMode acknowledgement,
        Set<UUID> users) {
      String ids =
          users.stream()
              .map(id -> "\"" + id + "\"")
              .sorted()
              .collect(java.util.stream.Collectors.joining(","));
      return new WorkflowDefinitions.Node(
          new Checkpoint(key, WORKFLOW_NOTIFICATION, Set.of(), 100),
          key,
          null,
          false,
          mode,
          acknowledgement,
          "{\"accountIds\":[" + ids + "]}",
          Set.of());
    }

    Edge edge(String key, String from, String to, Action action) {
      return new Edge(key, from, to, Set.of(action.signal));
    }

    WorkflowDefinitions.Primary primary(String from, Action action, String edge) {
      return new WorkflowDefinitions.Primary(new RouteKey(from, action.signal), edge);
    }
  }
}
