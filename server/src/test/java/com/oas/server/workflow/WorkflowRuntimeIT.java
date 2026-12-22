package com.oas.server.workflow;

import static com.oas.server.workflow.definition.WorkflowGraph.Action.*;
import static com.oas.server.workflow.definition.WorkflowGraph.Type.*;
import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.FoundationProperties;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowGraph.*;
import com.oas.server.workflow.execution.GraphDelivery;
import com.oas.server.workflow.execution.GraphExecution;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
class WorkflowRuntimeIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");

  @Test
  void oneReviewWinsWithIndependentDerivationAndDurableDelivery() throws Exception {
    var f = new Fixture();
    var workflow = f.tx.execute(s -> f.definitions.create(f.creator.id(), "Review"));
    f.tx.execute(
        s ->
            f.definitions.replaceDraft(
                f.creator.id(),
                workflow.workflowId(),
                workflow.versionId(),
                0,
                f.definition(),
                null));
    f.tx.execute(
        s ->
            f.definitions.publish(
                f.creator.id(), workflow.workflowId(), workflow.versionId(), 0, 1, null));

    var draft =
        f.tx.execute(
            s ->
                f.actions.createDraft(
                    f.creator,
                    workflow.workflowId(),
                    new Content("Original", "First revision", List.of())));
    assertTrue(
        f.tx.execute(s -> f.actions.draftEntries(f.creator, draft.id())).stream()
            .anyMatch(GraphLetterActions.Entry::available));
    assertThrows(
        MediaProblem.class, () -> f.tx.execute(s -> f.actions.draftEntries(f.other, draft.id())));
    var submitted = f.tx.execute(s -> f.actions.submit(f.creator, draft.id(), 0, null, null));
    assertTrue(f.letters.get(f.reviewer, draft.id()).canEditForDecision());

    // A persistence failure must leave all recipient effects retryable.
    f.jdbc.execute(
        """
        CREATE FUNCTION fail_delivery() RETURNS trigger LANGUAGE plpgsql AS $$
        BEGIN RAISE EXCEPTION 'fixture delivery failure'; END; $$;
        CREATE TRIGGER fail_delivery BEFORE INSERT ON notifications
        FOR EACH ROW EXECUTE FUNCTION fail_delivery()
        """);
    f.delivery().deliverPending();
    assertEquals(3, f.count("workflow_dispatches WHERE state='PENDING' AND attempts=1"));
    assertEquals(0, f.count("workflow_deliveries"));
    f.jdbc.execute("DROP TRIGGER fail_delivery ON notifications");
    f.jdbc.update("UPDATE workflow_dispatches SET next_attempt_at=now() WHERE state='PENDING'");
    // Simulate a backward database clock step after records were created.
    f.jdbc.update(
        "UPDATE workflow_dispatches SET created_at=clock_timestamp()+interval '1 hour' WHERE state='PENDING'");
    f.delivery().deliverPending();
    f.delivery().deliverPending();
    assertEquals(3, f.count("workflow_deliveries"));
    assertEquals(3, f.count("notifications"));

    f.jdbc.update(
        "UPDATE workflow_tasks SET created_at=clock_timestamp()+interval '1 hour' WHERE id=?",
        submitted.taskId());

    var saved = new Content("Winner revision", "Corrected before rejection", List.of());
    CountDownLatch firstWritten = new CountDownLatch(1);
    var contenderPid = new CompletableFuture<Integer>();
    try (var pool = Executors.newFixedThreadPool(2)) {
      var winner =
          pool.submit(
              () ->
                  f.tx.execute(
                      s -> {
                        var receipt =
                            f.actions.act(
                                f.reviewer,
                                draft.id(),
                                submitted.taskId(),
                                submitted.revisionId(),
                                REJECT,
                                saved,
                                "Needs correction");
                        firstWritten.countDown();
                        try {
                          int pid = contenderPid.get(2, TimeUnit.SECONDS);
                          long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                          while (!Boolean.TRUE.equals(
                              f.jdbc.queryForObject(
                                  "SELECT EXISTS(SELECT 1 FROM pg_locks WHERE pid=? AND NOT granted)",
                                  Boolean.class,
                                  pid))) {
                            if (System.nanoTime() >= deadline)
                              throw new AssertionError("Contender did not reach the database lock");
                            Thread.onSpinWait();
                          }
                        } catch (Exception ex) {
                          throw new AssertionError(ex);
                        }
                        return receipt;
                      }));
      var contender =
          pool.submit(
              () -> {
                await(firstWritten);
                return f.tx.execute(
                    s -> {
                      contenderPid.complete(
                          f.jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class));
                      return assertThrows(
                              ContractProblem.class,
                              () ->
                                  f.actions.act(
                                      f.other,
                                      draft.id(),
                                      submitted.taskId(),
                                      submitted.revisionId(),
                                      REJECT,
                                      new Content(
                                          "Losing revision", "Should never persist", List.of()),
                                      "Other reason"))
                          .code();
                    });
              });
      assertEquals("REJECTED", winner.get(15, TimeUnit.SECONDS).state());
      assertEquals("TASK_ALREADY_COMPLETED", contender.get(15, TimeUnit.SECONDS));
    }

    assertEquals(2, f.count("review_actions"));
    assertEquals(3, f.count("letter_revisions"));
    assertEquals(1, f.count("letters WHERE creation_kind='SYSTEM_DERIVED'"));
    assertEquals(1, f.count("execution_groups WHERE completed_at IS NULL"));
    UUID child =
        f.jdbc.queryForObject(
            "SELECT id FROM letters WHERE source_letter_id=?", UUID.class, draft.id());
    assertThrows(MediaProblem.class, () -> f.letters.get(f.creator, child));
    assertEquals("Winner revision", f.letters.get(f.childReviewer, child).title());
    assertFalse(f.letters.get(f.childReviewer, child).canEditForDecision());

    assertEquals("Original", f.letters.get(f.snapshot, draft.id()).title());
    assertEquals("ACTIVE", f.letters.get(f.snapshot, draft.id()).state());
    assertEquals("Winner revision", f.letters.get(f.live, draft.id()).title());
    assertEquals("REJECTED", f.letters.get(f.live, draft.id()).state());
    assertThrows(MediaProblem.class, () -> f.letters.get(f.notificationOnly, draft.id()));
    var notifications =
        new com.oas.server.notification.NotificationService(
            f.jdbc, f.guard, f.manager, Runnable::run);
    var notification =
        f.tx
            .execute(
                s ->
                    notifications.list(
                        f.notificationOnly.id(),
                        0,
                        null,
                        workflow.workflowId(),
                        null,
                        new com.oas.server.common.ListQuery(
                            0, 20, null, com.oas.server.common.ListQuery.Direction.DESC),
                        "createdAt"))
            .items()
            .getFirst();
    assertEquals(workflow.workflowId(), notification.workflowId());
    assertNull(notification.letterId());
    assertNull(notification.deliveryId());
    var ack =
        f.tx
            .execute(s -> f.delivery().acknowledgements(f.notificationOnly.id(), 0, false, 0, 20))
            .getFirst();
    assertNull(ack.letterId());
    assertThrows(
        ContractProblem.class,
        () ->
            f.tx.executeWithoutResult(
                s -> f.delivery().acknowledge(f.reviewer.id(), 0, ack.id(), null)));
    f.jdbc.update(
        "INSERT INTO reason_policy_overrides(operation_key,mode) VALUES ('letter.acknowledge','REQUIRED')");
    assertEquals(
        "REASON_POLICY_MISMATCH",
        assertThrows(
                ContractProblem.class,
                () ->
                    f.tx.executeWithoutResult(
                        s -> f.delivery().acknowledge(f.notificationOnly.id(), 0, ack.id(), null)))
            .code());
    f.tx.executeWithoutResult(
        s -> f.delivery().acknowledge(f.notificationOnly.id(), 0, ack.id(), "Received"));
    f.tx.executeWithoutResult(
        s -> f.delivery().acknowledge(f.notificationOnly.id(), 0, ack.id(), "Received"));
    assertEquals(1, f.count("audit_events WHERE action_key='letter.acknowledge'"));
    f.jdbc.update("DELETE FROM reason_policy_overrides WHERE operation_key='letter.acknowledge'");
    assertEquals(
        1, f.count("workflow_personal_acknowledgements WHERE acknowledged_at IS NOT NULL"));

    var repeated =
        f.tx.execute(s -> f.actions.resubmitDraft(f.creator, draft.id(), submitted.revisionId()));
    assertEquals(
        draft.id(),
        f.jdbc.queryForObject(
            "SELECT source_letter_id FROM letters WHERE id=?", UUID.class, repeated.id()));
    assertEquals("Original", repeated.title());
    f.tx.executeWithoutResult(s -> f.actions.deleteDraft(f.creator, repeated.id(), 0));
    assertEquals(0, f.count("letters WHERE id='" + repeated.id() + "'"));

    long suspended =
        f.tx.execute(
            s ->
                f.definitions.suspend(
                    f.creator.id(),
                    workflow.workflowId(),
                    workflow.versionId(),
                    2,
                    true,
                    "Hold work"));
    var responsibility = f.letters.get(f.childReviewer, child);
    assertTrue(responsibility.allowedActions().isEmpty());
    long resumed =
        f.tx.execute(
            s ->
                f.definitions.suspend(
                    f.creator.id(),
                    workflow.workflowId(),
                    workflow.versionId(),
                    suspended,
                    false,
                    "Resume work"));
    assertEquals(4, resumed);
    assertEquals(List.of("APPROVE"), f.letters.get(f.childReviewer, child).allowedActions());
    var impact =
        f.tx.execute(
            s ->
                f.definitions.terminationImpact(
                    f.system, workflow.workflowId(), workflow.versionId()));
    assertEquals(1, impact.activeInstances());
    f.tx.execute(
        s ->
            f.definitions.terminate(
                f.system,
                workflow.workflowId(),
                workflow.versionId(),
                impact.version(),
                true,
                "Terminate remaining work"));
    assertEquals(
        "TERMINATED",
        f.jdbc.queryForObject(
            "SELECT state FROM workflow_instances WHERE letter_id=?", String.class, child));
    assertThrows(MediaProblem.class, () -> f.letters.get(f.childReviewer, child));
    assertEquals("REJECTED", f.letters.get(f.creator, draft.id()).state());
  }

  private static void await(CountDownLatch latch) {
    try {
      assertTrue(latch.await(Duration.ofSeconds(10).toMillis(), TimeUnit.MILLISECONDS));
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new AssertionError(ex);
    }
  }

  private static final class Fixture {
    final JdbcTemplate jdbc;
    final DataSourceTransactionManager manager;
    final TransactionTemplate tx;
    final AuthorizationGuard guard;
    final AccountAuthorityReader authority;
    final WorkflowDefinitions definitions;
    final GraphExecution execution;
    final LetterService letters;
    final GraphLetterActions actions;
    final UUID unit = UUID.randomUUID();
    final UUID role = UUID.randomUUID();
    final UUID system = UUID.randomUUID();
    final Actor creator;
    final Actor reviewer;
    final Actor other;
    final Actor childReviewer;
    final Actor snapshot;
    final Actor live;
    final Actor notificationOnly;

    Fixture() {
      var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
      Flyway.configure().dataSource(source).load().migrate();
      jdbc = new JdbcTemplate(source);
      manager = new DataSourceTransactionManager(source);
      tx = new TransactionTemplate(manager);
      guard = new AuthorizationGuard(jdbc);
      authority = new AccountAuthorityReader(jdbc);
      var reason = new ReasonPolicyService(jdbc);
      var audit = new AuditWriter(jdbc);
      definitions = new WorkflowDefinitions(jdbc, guard, authority, reason, audit);
      execution = new GraphExecution(jdbc);
      var properties =
          new FoundationProperties(
              null,
              null,
              new FoundationProperties.Limits(1024, 4096, 10, 52428800),
              null,
              List.of());
      letters =
          new LetterService(
              jdbc, guard, org.mockito.Mockito.mock(MediaFiles.class), properties, manager);
      actions = new GraphLetterActions(jdbc, guard, authority, reason, letters, execution, audit);

      jdbc.update("INSERT INTO organizational_units(id,name) VALUES (?,'Office')", unit);
      jdbc.update("INSERT INTO roles(id,role_key,display_name) VALUES (?,'staff','Staff')", role);
      jdbc.update(
          """
          INSERT INTO users(id,username,display_name,password_hash,account_status,
            must_change_password,principal_kind) VALUES (?,'system','System','unused','ACTIVE',false,'SUPER_USER')
          """,
          system);
      jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
      creator = user("creator");
      reviewer = user("reviewer");
      other = user("other");
      childReviewer = user("child");
      snapshot = user("snapshot");
      live = user("live");
      notificationOnly = user("notification");
      jdbc.update("INSERT INTO user_workflow_scopes VALUES (?,'ALL_WORKFLOWS')", creator.id());
      jdbc.update(
          """
          INSERT INTO role_grants SELECT ?,id FROM permissions
          WHERE permission_key IN ('workflow.create','workflow.edit_draft','workflow.publish',
            'workflow.staffing_manage','workflow.suspend_resume','letter.read','letter.create',
            'letter.submit','letter.edit','letter.delete_draft','letter.resubmit','letter.reject','letter.approve','letter.acknowledge')
          """,
          role);
      jdbc.update(
          """
          INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.read'
          """,
          notificationOnly.id());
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

    GraphDelivery delivery() {
      return new GraphDelivery(jdbc, guard, execution, authority, manager);
    }

    int count(String expression) {
      return jdbc.queryForObject("SELECT count(*) FROM " + expression, Integer.class);
    }

    WorkflowDefinitions.Definition definition() {
      return new WorkflowDefinitions.Definition(
          List.of(
              node("entry", ENTRY, Set.of(SUBMIT), false, Set.of(creator.id())),
              node("review", HUMAN, Set.of(REJECT), true, Set.of(reviewer.id(), other.id())),
              node("child", HUMAN, Set.of(APPROVE), false, Set.of(childReviewer.id())),
              node("end", END, Set.of(), false, Set.of()),
              passive("snapshot", WorkflowDefinitions.ReferenceMode.SNAPSHOT, snapshot.id()),
              passive("live", WorkflowDefinitions.ReferenceMode.LIVE, live.id()),
              new WorkflowDefinitions.Node(
                  new Checkpoint("notification", WORKFLOW_NOTIFICATION, Set.of(), 100),
                  "Notification",
                  null,
                  false,
                  null,
                  WorkflowDefinitions.AcknowledgementMode.PERSONAL,
                  "{\"accountIds\":[\"" + notificationOnly.id() + "\"]}",
                  Set.of())),
          List.of(
              edge("review", "entry", "review", SUBMIT),
              edge("snapshot", "entry", "snapshot", SUBMIT),
              edge("live", "entry", "live", SUBMIT),
              edge("notification", "entry", "notification", SUBMIT),
              edge("reject", "review", "end", REJECT),
              edge("fork", "review", "child", REJECT),
              edge("approve", "child", "end", APPROVE)),
          List.of(
              primary("entry", SUBMIT, "review"),
              primary("review", REJECT, "reject"),
              primary("child", APPROVE, "approve")),
          WorkflowDefinitions.HistoryPolicy.PARTICIPANT_REVISIONS,
          WorkflowDefinitions.ResubmissionPolicy.CURRENT);
    }

    private WorkflowDefinitions.Node node(
        String key, Type type, Set<Action> actions, boolean editable, Set<UUID> staff) {
      return new WorkflowDefinitions.Node(
          new Checkpoint(key, type, actions, 0),
          key,
          type == END ? null : role,
          editable,
          null,
          null,
          null,
          staff);
    }

    private WorkflowDefinitions.Node passive(
        String key, WorkflowDefinitions.ReferenceMode mode, UUID staff) {
      return new WorkflowDefinitions.Node(
          new Checkpoint(key, PASSIVE_DELIVERY, Set.of(), 1),
          key,
          role,
          false,
          mode,
          WorkflowDefinitions.AcknowledgementMode.INFORMATIONAL,
          null,
          Set.of(staff));
    }

    private Edge edge(String key, String from, String to, Action action) {
      return new Edge(key, from, to, Set.of(action.signal));
    }

    private WorkflowDefinitions.Primary primary(String checkpoint, Action action, String edge) {
      return new WorkflowDefinitions.Primary(new RouteKey(checkpoint, action.signal), edge);
    }
  }
}
