package com.oas.server.letter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationHealth;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import com.oas.server.orchestration.LetterLifecycle;
import com.oas.server.orchestration.LetterUploads;
import com.oas.server.user.IdentityAdminService;
import com.oas.server.workflow.WorkflowConfigurationService;
import com.oas.server.workflow.WorkflowMembershipReader;
import com.oas.server.workflow.WorkflowQueries;
import com.oas.server.workflow.WorkflowStaffingService;
import com.oas.server.workflow.WorkflowStaffingService.Assignment;
import com.oas.server.workflow.WorkflowTree.Node;
import com.oas.server.workflow.execution.WorkflowExecution;
import com.oas.server.workflow.execution.WorkflowExecution.Decision;
import com.oas.server.workflow.execution.WorkflowExecution.Policy;
import com.oas.server.workflow.execution.WorkflowExecutionReader;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class LetterMediaIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");

  @Test
  void draftVersionAndLetterContextProtectMediaAndRetainHistoricalBytes(@TempDir Path root)
      throws Exception {
    var fixture = new Fixture(root);
    var draft = fixture.letters.create(fixture.author, "  Subject  ", "\n a  b \n");
    var other = fixture.letters.create(fixture.other, "", "");
    assertEquals("Subject", draft.title());
    assertEquals("\n a  b \n", draft.body());
    assertEquals(
        1,
        fixture
            .letters
            .list(fixture.author, LetterService.View.accessible, null, null, 0, 20)
            .totalItems());
    assertThrows(
        EmptyResultDataAccessException.class, () -> fixture.letters.get(fixture.other, draft.id()));

    var bytes = png();
    var file = fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes));
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.preview(fixture.other, draft.id(), file.id()));
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.cancel(fixture.other, other.id(), file.id()));
    var content = new Content("Subject", draft.body(), List.of(file.id()));
    assertEquals(
        "INVALID_ATTACHMENT",
        assertThrows(
                MediaProblem.class,
                () -> fixture.letters.save(fixture.other, other.id(), 0, content))
            .code);
    assertThrows(
        MediaProblem.class,
        () -> fixture.letters.openCurrent(fixture.author, draft.id(), file.id()));
    try (var preview = fixture.uploads.preview(fixture.author, draft.id(), file.id())) {
      assertArrayEquals(bytes, preview.input().readAllBytes());
    }

    assertEquals(1, fixture.letters.save(fixture.author, draft.id(), 0, content).draftVersion());
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                MediaProblem.class,
                () -> fixture.letters.save(fixture.author, draft.id(), 0, content))
            .code);
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.preview(fixture.author, draft.id(), file.id()));
    assertThrows(
        MediaProblem.class, () -> fixture.uploads.cancel(fixture.author, draft.id(), file.id()));

    var response = new MockHttpServletResponse();
    LetterController.write(
        fixture.letters.openCurrent(fixture.author, draft.id(), file.id()), response);
    assertEquals("image/png", response.getContentType());
    assertEquals("private, no-store", response.getHeader("Cache-Control"));
    assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
    assertTrue(response.getHeader("Content-Disposition").startsWith("inline;"));
    assertArrayEquals(bytes, response.getContentAsByteArray());

    Instant time = Instant.parse("2026-11-29T10:00:00Z");
    var revision =
        fixture.transactions.execute(
            status -> fixture.letters.snapshotInitial(fixture.author, draft.id(), 1, time));
    assertEquals(time, revision.createdAt());
    assertEquals(fixture.author.id(), revision.createdBy());
    assertEquals(content, revision.content());
    assertEquals(
        revision.id(),
        fixture
            .transactions
            .execute(
                status ->
                    fixture.letters.snapshotNext(
                        fixture.other, draft.id(), revision.id(), content, time))
            .id());
    var changed = new Content("Reviewed title", draft.body(), List.of());
    var next =
        fixture.transactions.execute(
            status ->
                fixture.letters.snapshotNext(
                    fixture.other, draft.id(), revision.id(), changed, time.plusSeconds(1)));
    assertEquals(2, next.revisionNumber());
    assertEquals(fixture.other.id(), next.createdBy());
    assertEquals(changed, next.content());
    assertThrows(
        MediaProblem.class,
        () -> fixture.letters.openRevision(fixture.author, draft.id(), revision.id(), file.id()));

    fixture.letters.save(
        fixture.author, draft.id(), 1, new Content("Subject", draft.body(), List.of()));
    fixture.jdbc.update("UPDATE media_files SET cleanup_after=now() WHERE id=?", file.id());
    fixture.files.clean();
    assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(file.id().toString())));
    assertEquals(
        1,
        fixture.jdbc.queryForObject(
            "SELECT count(*) FROM revision_files WHERE revision_id=? AND file_id=?",
            Integer.class,
            revision.id(),
            file.id()));
  }

  @Test
  void scannerErrorsAndPromotionRollbackNeverPublishAndAreReconciled(@TempDir Path root)
      throws Exception {
    var fixture = new Fixture(root);
    var draft = fixture.letters.create(fixture.author, "", "");
    var bytes = png();
    var tooLarge = new byte[1025];
    System.arraycopy(bytes, 0, tooLarge, 0, bytes.length);
    assertEquals(
        "FILE_TOO_LARGE",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(tooLarge)))
            .code);
    verify(fixture.scanner, never()).scan(any());

    var disabled =
        new ScannerConnection(
            new FoundationProperties(
                new FoundationProperties.Scanner(
                    false, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
                fixture.properties.storage(),
                fixture.properties.limits(),
                null,
                List.of()));
    var dev =
        new LetterUploads(
            fixture.lifecycle,
            fixture.files,
            new MediaStaging(fixture.files, fixture.properties, disabled, fixture.manager),
            fixture.manager);
    assertNotNull(dev.upload(fixture.author, draft.id(), () -> part(bytes)));
    assertEquals(
        1,
        fixture.jdbc.queryForObject(
            "SELECT count(*) FROM media_files WHERE state='READY' AND upload_letter_id=?",
            Integer.class,
            draft.id()));

    when(fixture.scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.UNAVAILABLE, null));
    assertEquals(
        "SCANNER_UNAVAILABLE",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);
    when(fixture.scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.INFECTED, null));
    assertEquals(
        "MALWARE_DETECTED",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);

    when(fixture.scanner.scan(any()))
        .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null));
    fixture.jdbc.execute(
        "ALTER TABLE media_files ADD CONSTRAINT force_ready_rollback CHECK (state<>'READY') NOT VALID");
    try {
      var existing =
          fixture.jdbc.queryForList(
              "SELECT id FROM media_files WHERE upload_letter_id=?", UUID.class, draft.id());
      assertThrows(
          DataIntegrityViolationException.class,
          () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)));
      var added =
          fixture
              .jdbc
              .queryForList(
                  "SELECT id FROM media_files WHERE upload_letter_id=?", UUID.class, draft.id())
              .stream()
              .filter(id -> !existing.contains(id))
              .toList();
      assertEquals(1, added.size());
      UUID orphan = added.getFirst();
      assertTrue(Files.isRegularFile(root.resolve("ready/images").resolve(orphan.toString())));
      assertThrows(
          MediaProblem.class, () -> fixture.uploads.preview(fixture.author, draft.id(), orphan));
      fixture.jdbc.update(
          "UPDATE media_files SET cleanup_after=now() WHERE upload_letter_id=? AND state<>'READY'",
          draft.id());
      fixture.files.clean();
      assertFalse(Files.exists(root.resolve("ready/images").resolve(orphan.toString())));
      assertEquals(
          0,
          fixture.jdbc.queryForObject(
              "SELECT count(*) FROM media_files WHERE upload_letter_id=? AND state<>'READY'",
              Integer.class,
              draft.id()));
    } finally {
      fixture.jdbc.execute("ALTER TABLE media_files DROP CONSTRAINT force_ready_rollback");
    }

    when(fixture.scanner.scan(any()))
        .thenAnswer(
            invocation -> {
              assertFalse(
                  org.springframework.transaction.support.TransactionSynchronizationManager
                      .isActualTransactionActive());
              try (var writer = Executors.newSingleThreadExecutor()) {
                writer
                    .submit(
                        () ->
                            fixture.letters.save(
                                fixture.author,
                                draft.id(),
                                0,
                                new Content("Changed", "", List.of())))
                    .get(5, TimeUnit.SECONDS);
              }
              return new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null);
            });
    assertEquals(
        "STALE_VERSION",
        assertThrows(
                MediaProblem.class,
                () -> fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes)))
            .code);
    doReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null))
        .when(fixture.scanner)
        .scan(any());
    var cancelled = fixture.uploads.upload(fixture.author, draft.id(), () -> part(bytes));
    fixture.uploads.cancel(fixture.author, draft.id(), cancelled.id());
    assertThrows(
        MediaProblem.class,
        () -> fixture.uploads.preview(fixture.author, draft.id(), cancelled.id()));
  }

  @Test
  void executionRetainsExactRevisionsAndInheritsOnlyCurrentResponsibility(@TempDir Path root)
      throws Exception {
    var f = new Fixture(root);
    var reviewer = f.other;
    var middle = f.staff();
    var initialApprover = f.staff();
    var successor = f.staff();
    var nextSuccessor = f.staff();
    UUID workflow = f.workflow(f.author, reviewer, middle, initialApprover);
    var draft = f.letters.create(f.author, "Initial", "Saved content");
    var originalBytes = png();
    var file = f.uploads.upload(f.author, draft.id(), () -> part(originalBytes));
    f.letters.save(
        f.author, draft.id(), 0, new Content("Initial", "Saved content", List.of(file.id())));
    var submitted = f.tx(() -> f.lifecycle.submit(f.author, draft.id(), workflow, 1));
    UUID letter = draft.id();
    assertEquals("UNDER_APPROVAL", submitted.state());
    assertThrows(
        EmptyResultDataAccessException.class, () -> f.letters.get(initialApprover, letter));
    assertThrows(EmptyResultDataAccessException.class, () -> f.letters.get(f.superUser(), letter));
    assertEquals(
        0,
        f.letters
            .list(initialApprover, LetterService.View.accessible, null, null, 0, 20)
            .totalItems());

    var copy = f.tx(() -> f.lifecycle.copy(reviewer, letter, false));
    assertNull(copy.rejectedSourceId());
    assertEquals(file.id(), copy.attachments().getFirst().id());
    UUID pause = f.staffing.pause(f.superUser().id(), workflow, null, f.version(workflow), "Pause");
    var first = f.letters.get(reviewer, letter);
    assertFalse(first.allowedActions().contains("VERIFY"));
    assertEquals(
        "WORKFLOW_PAUSED",
        assertThrows(MediaProblem.class, () -> f.review(reviewer, first, Decision.VERIFY, null))
            .code);
    f.staffing.pause(f.superUser().id(), workflow, pause, f.version(workflow), "Resume");
    var uploadPause = new java.util.concurrent.atomic.AtomicReference<UUID>();
    doAnswer(
            invocation -> {
              uploadPause.set(
                  f.staffing.pause(
                      f.superUser().id(),
                      workflow,
                      null,
                      f.version(workflow),
                      "Pause during scan"));
              return new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null);
            })
        .when(f.scanner)
        .scan(any());
    assertEquals(
        "WORKFLOW_PAUSED",
        assertThrows(
                MediaProblem.class,
                () -> f.uploads.upload(reviewer, letter, () -> part(originalBytes)))
            .code);
    doReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null))
        .when(f.scanner)
        .scan(any());
    f.staffing.pause(
        f.superUser().id(), workflow, uploadPause.get(), f.version(workflow), "Resume");
    f.identity.setEnabled(f.superUser().id(), initialApprover.id(), 0, false, "Unavailable");
    assertEquals(
        "ROUTE_UNAVAILABLE",
        assertThrows(MediaProblem.class, () -> f.review(reviewer, first, Decision.VERIFY, null))
            .code);
    f.identity.setEnabled(f.superUser().id(), initialApprover.id(), 1, true, "Available");
    var approver = new Actor(initialApprover.id(), 2);
    f.workflows.setDraining(f.superUser().id(), workflow, f.version(workflow), "Drain", true);
    var edited =
        f.review(
            reviewer, first, Decision.VERIFY, new Content("Revised", "Saved content", List.of()));
    assertNotEquals(first.currentRevisionId(), edited.revisionId());
    assertThrows(EmptyResultDataAccessException.class, () -> f.letters.get(reviewer, letter));
    f.grantHistory(reviewer);
    assertEquals("Revised", f.letters.get(reviewer, letter).title());

    f.identity.setEnabled(f.superUser().id(), reviewer.id(), 0, false, "Passed step unavailable");
    var unchanged =
        f.review(
            middle,
            f.letters.get(middle, letter),
            Decision.VERIFY,
            new Content("Revised", "Saved content", List.of()));
    assertEquals(edited.revisionId(), unchanged.revisionId());

    var current = f.letters.get(approver, letter);
    f.rejectLegacy(approver, current);
    var rejected = f.letters.get(f.author, letter);
    assertEquals("REJECTED", rejected.state());
    assertEquals("Revised", rejected.title());
    assertEquals(2, f.letters.revisions(f.author, letter, 0, 20).totalItems());
    try (var bytes =
        f.letters.openRevision(f.author, letter, submitted.currentRevisionId(), file.id())) {
      assertArrayEquals(originalBytes, bytes.input().readAllBytes());
    }
    var history = f.tx(() -> f.lifecycle.history(f.author, letter));
    assertEquals(4, history.acknowledgements().size());
    assertEquals(4, history.actions().size());
    assertEquals(edited.revisionId(), history.actions().getLast().revisionId());
    UUID origin = history.steps().getFirst().nodeId();

    f.replace(workflow, origin, f.author, successor);
    var tasks = f.tx(() -> f.lifecycle.acknowledgements(successor, false, 0, 20));
    assertEquals(1, tasks.totalItems());
    assertTrue(tasks.items().getFirst().inherited());
    f.staffing.pause(
        f.superUser().id(), workflow, null, f.version(workflow), "Pause after outcome");
    f.tx(() -> f.lifecycle.complete(successor, tasks.items().getFirst().id()));
    var correction = f.tx(() -> f.lifecycle.copy(successor, letter, true));
    assertEquals(letter, correction.rejectedSourceId());
    assertEquals("DRAFT", correction.state());
    assertNull(correction.instanceId());
    f.replace(workflow, origin, successor, nextSuccessor);
    assertThrows(EmptyResultDataAccessException.class, () -> f.letters.get(successor, letter));
    assertNull(f.letters.get(successor, correction.id()).rejectedSourceId());
    assertEquals(
        letter, f.tx(() -> f.lifecycle.copy(nextSuccessor, letter, true)).rejectedSourceId());
    assertEquals("REJECTED", f.letters.get(f.author, letter).state());
    assertEquals(history.actions(), f.tx(() -> f.lifecycle.history(f.author, letter)).actions());
  }

  @Test
  void rootSubmitIsAtomicAndPolicyAppliesOnlyAtOutcome(@TempDir Path root) throws Exception {
    var f = new Fixture(root);
    UUID workflow = f.workflow(f.author);
    var draft = f.letters.create(f.author, "Root origin", "Body");
    var second = f.letters.create(f.author, "Later", "Body");
    try {
      var approved =
          f.race(
              () -> f.lifecycle.submit(f.author, draft.id(), workflow, 0),
              () -> f.lifecycle.submit(f.author, draft.id(), workflow, 0),
              MediaProblem.class);
      assertEquals("APPROVED", approved.state());
      var history = f.tx(() -> f.lifecycle.history(f.author, draft.id()));
      assertEquals(1, history.steps().size());
      assertEquals(2, history.actions().size());
      assertEquals(1, history.acknowledgements().size());
      f.tx(
          () ->
              f.lifecycle.setPolicy(f.superUser(), new Policy(true, false), "Approval switch off"));
      assertEquals(
          "APPROVED", f.tx(() -> f.lifecycle.submit(f.author, second.id(), workflow, 0)).state());
      assertTrue(
          f.tx(() -> f.lifecycle.history(f.author, second.id())).acknowledgements().isEmpty());
      assertEquals(
          1, f.tx(() -> f.lifecycle.acknowledgements(f.author, false, 0, 20)).totalItems());

      var waiting = f.staff();
      UUID routed = f.workflow(f.author, f.other, waiting);
      var early = f.letters.create(f.author, "Early rejection", "Body");
      f.tx(() -> f.lifecycle.submit(f.author, early.id(), routed, 0));
      f.rejectLegacy(f.other, f.letters.get(f.other, early.id()));
      var outcome = f.tx(() -> f.lifecycle.history(f.author, early.id()));
      assertEquals(3, outcome.steps().size());
      assertEquals(2, outcome.acknowledgements().size());
      assertEquals(0, f.tx(() -> f.lifecycle.acknowledgements(waiting, false, 0, 20)).totalItems());

      f.tx(
          () ->
              f.lifecycle.setPolicy(
                  f.superUser(), new Policy(false, false), "Rejection switch off"));
      var disabled = f.letters.create(f.author, "Rejection without tasks", "Body");
      f.tx(() -> f.lifecycle.submit(f.author, disabled.id(), routed, 0));
      f.rejectLegacy(f.other, f.letters.get(f.other, disabled.id()));
      var withoutTasks = f.tx(() -> f.lifecycle.history(f.author, disabled.id()));
      assertTrue(withoutTasks.acknowledgements().isEmpty());
      var replacement = f.staff();
      f.replace(routed, withoutTasks.steps().getFirst().nodeId(), f.author, replacement);
      assertEquals(
          disabled.id(),
          f.tx(() -> f.lifecycle.copy(replacement, disabled.id(), true)).rejectedSourceId());
    } finally {
      f.tx(() -> f.lifecycle.setPolicy(f.superUser(), new Policy(true, true), "Restore policy"));
    }
  }

  @Test
  void competingDecisionRechecksPauseHandoverCredentialsAndOtherDecision(@TempDir Path root)
      throws Exception {
    var f = new Fixture(root);
    var reviewer = f.other;
    var successor = f.staff();
    var approver = f.staff();
    UUID workflow = f.workflow(f.author, reviewer, approver);
    var draft = f.letters.create(f.author, "Review race", "Body");
    UUID letter = draft.id();
    f.tx(() -> f.lifecycle.submit(f.author, letter, workflow, 0));
    var review = f.letters.get(reviewer, letter);
    UUID pause =
        f.race(
            () ->
                f.staffing.pause(
                    f.superUser().id(), workflow, null, f.version(workflow), "Concurrent pause"),
            () -> f.review(reviewer, review, Decision.VERIFY, null),
            MediaProblem.class);
    f.staffing.pause(f.superUser().id(), workflow, pause, f.version(workflow), "Resume");
    UUID node = f.tx(() -> f.lifecycle.history(f.author, letter)).steps().get(1).nodeId();
    f.race(
        () -> {
          f.replace(workflow, node, reviewer, successor);
          return node;
        },
        () -> f.review(reviewer, review, Decision.VERIFY, null),
        MediaProblem.class);
    var inherited = f.letters.get(successor, letter);
    f.race(
        () -> {
          f.identity.setEnabled(f.superUser().id(), successor.id(), 0, false, "Concurrent disable");
          return successor;
        },
        () -> f.review(successor, inherited, Decision.VERIFY, null),
        SecurityException.class);
    f.identity.setEnabled(f.superUser().id(), successor.id(), 1, true, "Restore access");
    var restored = new Actor(successor.id(), 2);
    f.grantHistory(restored);
    f.race(
        () -> f.review(restored, inherited, Decision.VERIFY, null),
        () -> f.review(restored, inherited, Decision.VERIFY, null),
        MediaProblem.class);
    assertEquals(2, f.tx(() -> f.lifecycle.history(f.author, letter)).actions().size());
    assertEquals(
        "APPROVED",
        f.review(approver, f.letters.get(approver, letter), Decision.APPROVE, null).state());
  }

  @Test
  void retirementAndCleanActivationPreserveHistoricalRoutesAndResolveTasks(@TempDir Path root)
      throws Exception {
    var f = new Fixture(root);
    var reviewer = f.other;
    UUID workflow = f.workflow(f.author, reviewer);
    UUID admin = f.superUser().id();
    var first = f.letters.create(f.author, "Completed before retirement", "Body");
    f.tx(() -> f.lifecycle.submit(f.author, first.id(), workflow, 0));
    f.review(reviewer, f.letters.get(reviewer, first.id()), Decision.APPROVE, null);
    var pending = f.letters.create(f.author, "Submitted before retirement", "Body");
    var started = f.tx(() -> f.lifecycle.submit(f.author, pending.id(), workflow, 0));
    var original = f.tx(() -> f.lifecycle.history(f.author, started.id()));
    UUID origin = original.steps().getFirst().nodeId();
    UUID rootNode = original.steps().getLast().nodeId();
    List<Node> replacement = List.of(new Node("root", null, f.role, reviewer.id(), rootNode));
    assertThrows(
        MediaProblem.class,
        () ->
            f.tx(
                () ->
                    f.workflows.activate(
                        admin, workflow, f.version(workflow), "Replace structure", replacement)));
    UUID task =
        f.tx(() -> f.lifecycle.acknowledgements(f.author, false, 0, 20)).items().getFirst().id();
    f.race(
        () -> {
          f.staffing.retire(
              admin, workflow, origin, f.version(workflow), "Retire completed origin");
          return null;
        },
        () -> f.lifecycle.complete(f.author, task),
        org.springframework.dao.EmptyResultDataAccessException.class);
    assertEquals(0, f.tx(() -> f.lifecycle.acknowledgements(f.author, true, 0, 20)).totalItems());
    var firstHistory = f.tx(() -> f.lifecycle.history(f.author, first.id()));
    assertTrue(
        firstHistory.acknowledgements().stream()
            .anyMatch(a -> a.state().equals("NO_LONGER_REQUIRED") && admin.equals(a.resolvedBy())));
    f.review(reviewer, f.letters.get(reviewer, started.id()), Decision.APPROVE, null);
    var historical = f.tx(() -> f.lifecycle.history(f.author, started.id()));
    assertEquals("NO_LONGER_REQUIRED", historical.acknowledgements().getFirst().state());
    assertEquals("OUTSTANDING", historical.acknowledgements().getLast().state());
    var activated =
        f.tx(
            () ->
                f.workflows.activate(
                    admin, workflow, f.version(workflow), "Keep root only", replacement));
    assertNotEquals(original.instance().versionId(), activated.versionId());
    assertEquals(original.steps(), f.tx(() -> f.lifecycle.history(f.author, started.id())).steps());
    assertEquals(2, f.tx(() -> f.letters.workCounts(reviewer)).acknowledgements());
  }

  @Test
  void terminationWinsAgainstPendingDecisionAndReactivationKeepsLetterTerminal(@TempDir Path root)
      throws Exception {
    var f = new Fixture(root);
    UUID admin = f.superUser().id();
    UUID workflow = f.workflow(f.author, f.other);
    var draft = f.letters.create(f.author, "Terminate me", "Body");
    f.tx(() -> f.lifecycle.submit(f.author, draft.id(), workflow, 0));
    var review = f.letters.get(f.other, draft.id());
    var preview = f.tx(() -> f.workflows.terminationImpact(admin, workflow));
    assertEquals(1, preview.affectedInstances());
    var result =
        f.race(
            () -> f.workflows.terminate(admin, workflow, preview.version(), "Emergency", true),
            () -> f.review(f.other, review, Decision.APPROVE, null),
            MediaProblem.class);
    assertEquals(1, result.affectedInstances());
    f.workflows.reactivate(admin, workflow, result.version(), "Resume future intake");
    var history = f.tx(() -> f.lifecycle.history(f.author, draft.id()));
    assertEquals("TERMINATED", history.instance().state());
    assertEquals("Emergency", history.instance().terminationReason());
    assertEquals(1, history.actions().size());
    assertTrue(history.acknowledgements().isEmpty());
  }

  @Test
  void submissionWinsAgainstCleanActivation(@TempDir Path root) throws Exception {
    var f = new Fixture(root);
    UUID admin = f.superUser().id();
    UUID workflow = f.workflow(f.author, f.other);
    var draft = f.letters.create(f.author, "Submit first", "Body");
    long expected = f.version(workflow);
    var tree = List.of(new Node("root", null, f.role, f.other.id()));
    f.race(
        () -> f.lifecycle.submit(f.author, draft.id(), workflow, 0),
        () -> f.tx(() -> f.workflows.activate(admin, workflow, expected, "Replace", tree)),
        MediaProblem.class);
    assertEquals(expected, f.version(workflow));
  }

  @Test
  void queuesRemainAccurateWhenNotificationsAreDisabledOrFailAndAuditRollsBack(@TempDir Path root)
      throws Exception {
    var f = new Fixture(root);
    UUID admin = f.superUser().id();
    UUID workflow = f.workflow(f.author, f.other);
    var waiting = f.staff();
    f.tx(() -> f.notifications.setPreference(f.other.id(), 0, false));
    var draft = f.letters.create(f.author, "First", "Body");
    var second = f.letters.create(f.author, "Second", "Body");
    f.tx(() -> f.lifecycle.submit(f.author, draft.id(), workflow, 0));
    assertEquals(
        0,
        f.tx(
                () ->
                    f.notifications.list(
                        f.other.id(),
                        0,
                        null,
                        null,
                        null,
                        new com.oas.server.common.ListQuery(
                            0, 20, null, com.oas.server.common.ListQuery.Direction.DESC),
                        "createdAt"))
            .totalItems());
    f.tx(() -> f.notifications.setPreference(f.other.id(), 0, true));
    f.failNotifications = true;
    f.tx(() -> f.lifecycle.submit(f.author, second.id(), workflow, 0));
    assertEquals(
        0,
        f.tx(
                () ->
                    f.notifications.list(
                        f.other.id(),
                        0,
                        null,
                        null,
                        null,
                        new com.oas.server.common.ListQuery(
                            0, 20, null, com.oas.server.common.ListQuery.Direction.DESC),
                        "createdAt"))
            .totalItems());
    assertEquals(0, f.tx(() -> f.letters.workCounts(waiting)).reviews());
    assertEquals(2, f.tx(() -> f.letters.workCounts(f.other)).reviews());
    var page = f.tx(() -> f.letters.work(f.other, LetterService.WorkKind.REVIEWS, 1, 1));
    assertEquals(2, page.totalItems());
    assertEquals(1, page.items().size());
    assertFalse(page.items().getFirst().inherited());
    UUID node = f.tx(() -> f.lifecycle.history(f.author, draft.id())).steps().getLast().nodeId();
    f.replace(workflow, node, f.other, waiting);
    assertEquals(0, f.tx(() -> f.letters.workCounts(f.other)).reviews());
    assertTrue(
        f.tx(() -> f.letters.work(waiting, LetterService.WorkKind.REVIEWS, 0, 1))
            .items()
            .getFirst()
            .inherited());
    long version = f.version(workflow);
    assertThrows(
        IllegalStateException.class,
        () ->
            f.tx(
                () -> {
                  f.workflows.terminate(admin, workflow, version, "Rollback sentinel", true);
                  throw new IllegalStateException();
                }));
    assertEquals(version, f.version(workflow));
    assertEquals(2, f.tx(() -> f.letters.workCounts(waiting)).reviews());
    var filter =
        new com.oas.server.audit.AuditReader.Filter(
            null, "workflow", workflow, "workflow.terminate", null, null);
    assertEquals(
        0,
        f.tx(() -> f.auditReader.list(f.protectedSuperUser().id(), 0, filter, 0, 20)).totalItems());
    assertThrows(
        SecurityException.class,
        () -> f.tx(() -> f.auditReader.list(waiting.id(), 0, filter, 0, 20)));
    f.failNotifications = false;
    f.review(waiting, f.letters.get(waiting, draft.id()), Decision.APPROVE, null);
    var message =
        f.tx(
                () ->
                    f.notifications.list(
                        f.author.id(),
                        0,
                        true,
                        null,
                        null,
                        new com.oas.server.common.ListQuery(
                            0, 20, null, com.oas.server.common.ListQuery.Direction.DESC),
                        "createdAt"))
            .items()
            .getFirst();
    assertEquals("LETTER_APPROVED", message.eventKey());
    f.tx(
        () -> {
          f.notifications.read(f.author.id(), 0, message.id());
          return null;
        });
    assertEquals(
        0,
        f.tx(
                () ->
                    f.notifications.list(
                        f.author.id(),
                        0,
                        true,
                        null,
                        null,
                        new com.oas.server.common.ListQuery(
                            0, 20, null, com.oas.server.common.ListQuery.Direction.DESC),
                        "createdAt"))
            .totalItems());
    assertEquals(1, f.tx(() -> f.letters.workCounts(f.author)).acknowledgements());
  }

  @Test
  void scopedAuditRequiresEveryAffectedUnitAndFiltersCounts(@TempDir Path root) throws Exception {
    var f = new Fixture(root);
    Actor administrator = f.protectedSuperUser();
    UUID secondUnit = UUID.randomUUID();
    f.jdbc.update(
        "INSERT INTO organizational_units(id,name) VALUES(?,?)", secondUnit, "Other fixture");
    Actor hr = f.account(f.unit, f.role);
    f.jdbc.update("INSERT INTO user_unit_scopes(user_id,mode) VALUES(?,'OWN_UNIT')", hr.id());
    f.jdbc.update(
        "INSERT INTO user_workflow_scopes(user_id,mode) VALUES(?,'SELECTED_WORKFLOWS')", hr.id());
    f.jdbc.update(
        """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
        SELECT ?,id,'ALLOW' FROM permissions WHERE permission_key='audit.read'
        """,
        hr.id());
    UUID target = UUID.randomUUID();
    f.jdbc.update(
        "INSERT INTO workflows(id,name,mode) VALUES(?,'Scoped audit fixture','OPEN')", target);
    f.jdbc.update(
        "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES(?,?)", hr.id(), target);
    UUID allowed = UUID.randomUUID(), denied = UUID.randomUUID(), empty = UUID.randomUUID();
    var writer = new AuditWriter(f.jdbc);
    var own = new AuditWriter.Unit(f.unit, "Fixture");
    var other = new AuditWriter.Unit(secondUnit, "Other fixture");
    f.tx(
        () -> {
          var snapshot = writer.actorSnapshot(administrator.id());
          writer.append(
              allowed,
              administrator.id(),
              false,
              "workflow.test",
              "workflow",
              target,
              null,
              snapshot,
              "{}",
              List.of(own));
          writer.append(
              denied,
              administrator.id(),
              false,
              "workflow.test",
              "workflow",
              target,
              null,
              snapshot,
              "{}",
              List.of(own, other));
          writer.append(
              empty,
              administrator.id(),
              false,
              "workflow.test",
              "workflow",
              target,
              null,
              snapshot,
              "{\"workflowId\":\"" + UUID.randomUUID() + "\"}",
              List.of());
          return null;
        });
    var filter =
        new com.oas.server.audit.AuditReader.Filter(null, "workflow", target, null, null, null);
    assertEquals(
        3, f.tx(() -> f.auditReader.list(administrator.id(), 0, filter, 0, 1)).totalItems());
    var scoped = f.tx(() -> f.auditReader.list(hr.id(), 0, filter, 0, 1));
    assertEquals(1, scoped.totalItems());
    assertEquals(allowed, scoped.items().getFirst().id());
    assertThrows(
        EmptyResultDataAccessException.class,
        () -> f.tx(() -> f.auditReader.detail(hr.id(), 0, denied)));
    assertThrows(
        EmptyResultDataAccessException.class,
        () -> f.tx(() -> f.auditReader.detail(hr.id(), 0, empty)));
  }

  private static byte[] png() throws Exception {
    var png = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", png);
    return png.toByteArray();
  }

  private static MockMultipartFile part(byte[] bytes) {
    return new MockMultipartFile("file", "file.png", "image/png", bytes);
  }

  private static final class Fixture {
    final JdbcTemplate jdbc;
    final DataSourceTransactionManager manager;
    final TransactionTemplate transactions;
    final FoundationProperties properties;
    final ScannerConnection scanner = mock(ScannerConnection.class);
    final MediaFiles files;
    final LetterService letters;
    final LetterLifecycle lifecycle;
    final LetterUploads uploads;
    final Actor author;
    final Actor other;
    final UUID unit;
    final UUID role;
    final WorkflowConfigurationService workflows;
    final WorkflowStaffingService staffing;
    final IdentityAdminService identity;
    final com.oas.server.notification.NotificationService notifications;
    final com.oas.server.audit.AuditReader auditReader;
    boolean failNotifications;

    Fixture(Path root) throws Exception {
      var dataSource =
          new DriverManagerDataSource(
              DATABASE.getJdbcUrl(), DATABASE.getUsername(), DATABASE.getPassword());
      Flyway.configure().dataSource(dataSource).load().migrate();
      jdbc = new JdbcTemplate(dataSource);
      jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
      manager = new DataSourceTransactionManager(dataSource);
      transactions = new TransactionTemplate(manager);
      properties =
          new FoundationProperties(
              new FoundationProperties.Scanner(
                  true, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
              new FoundationProperties.Storage(root, 1),
              new FoundationProperties.Limits(1024, 4096, 10, 52428800),
              null,
              List.of());
      var env = new MockEnvironment();
      env.setActiveProfiles("dev");
      new FoundationHealth(dataSource, env, properties, scanner);
      when(scanner.enabled()).thenReturn(true);
      when(scanner.scan(any()))
          .thenReturn(new ScannerConnection.ScanResult(ScannerConnection.Verdict.CLEAN, null));
      files = new MediaFiles(jdbc, manager, properties, 86400, 3600);
      letters = new LetterService(jdbc, new AuthorizationGuard(jdbc), files, properties, manager);
      var guard = new AuthorizationGuard(jdbc);
      var memberships = new WorkflowMembershipReader(jdbc);
      notifications =
          new com.oas.server.notification.NotificationService(
              jdbc,
              guard,
              manager,
              command -> {
                if (failNotifications) throw new java.util.concurrent.RejectedExecutionException();
                command.run();
              });
      auditReader = new com.oas.server.audit.AuditReader(jdbc, guard);
      var execution = new WorkflowExecution(jdbc, notifications);
      var reader = new WorkflowExecutionReader(jdbc);
      lifecycle =
          new LetterLifecycle(
              guard,
              letters,
              new WorkflowQueries(jdbc, guard, memberships, manager),
              memberships,
              execution,
              reader,
              new AuditWriter(jdbc));
      uploads =
          new LetterUploads(
              lifecycle, files, new MediaStaging(files, properties, scanner, manager), manager);
      unit = UUID.randomUUID();
      role = UUID.randomUUID();
      var audit = new AuditWriter(jdbc);
      workflows = new WorkflowConfigurationService(jdbc, guard, audit, execution, reader, manager);
      staffing = new WorkflowStaffingService(jdbc, guard, audit, execution, reader, manager);
      identity = new IdentityAdminService(jdbc, guard, memberships, audit, manager);
      jdbc.update("INSERT INTO organizational_units(id,name) VALUES(?,?)", unit, "Unit " + unit);
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES(?,?,?)",
          role,
          "role_" + role.toString().replace("-", ""),
          "Staff");
      jdbc.update(
          """
          INSERT INTO role_grants(role_id,permission_id)
          SELECT ?,id FROM permissions WHERE permission_key IN ('letter.create','letter.submit','letter.review','letter.acknowledge','letter.edit_review')
          """,
          role);
      author = account(unit, role);
      other = account(unit, role);
    }

    <T> T tx(Supplier<T> command) {
      return transactions.execute(status -> command.get());
    }

    Actor staff() {
      return account(unit, role);
    }

    Actor superUser() {
      UUID id =
          jdbc
              .query(
                  """
          SELECT u.id FROM users u JOIN roles r ON r.id=u.role_id WHERE r.role_key='super_user'
          """,
                  (rs, n) -> rs.getObject(1, UUID.class))
              .stream()
              .findFirst()
              .orElse(null);
      if (id != null) return new Actor(id, 0);
      UUID suRole = UUID.randomUUID();
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES(?,'super_user','Super User')",
          suRole);
      return account(unit, suRole);
    }

    Actor protectedSuperUser() {
      var existing =
          jdbc.queryForList("SELECT id FROM users WHERE principal_kind='SUPER_USER'", UUID.class);
      if (!existing.isEmpty()) return new Actor(existing.getFirst(), 0);
      UUID id = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
          VALUES(?,'protected-fixture','Protected fixture','unused','ACTIVE',false,'SUPER_USER')
          """,
          id);
      return new Actor(id, 0);
    }

    UUID workflow(Actor... route) {
      var nodes = new ArrayList<Node>();
      for (int i = 0; i < route.length; i++) {
        nodes.add(
            new Node(
                "node-" + i,
                i + 1 == route.length ? null : "node-" + (i + 1),
                role,
                route[i].id()));
      }
      var workflow = workflows.create(superUser().id(), "Fixture " + UUID.randomUUID(), nodes);
      workflows.reactivate(superUser().id(), workflow.id(), 0, "Open fixture");
      return workflow.id();
    }

    long version(UUID workflow) {
      return jdbc.queryForObject("SELECT version FROM workflows WHERE id=?", Long.class, workflow);
    }

    void replace(UUID workflow, UUID node, Actor previous, Actor next) {
      staffing.replace(
          superUser().id(),
          new Assignment(workflow, node, previous.id(), version(workflow)),
          next.id(),
          "Replacement");
    }

    void grantHistory(Actor actor) {
      jdbc.update(
          """
          INSERT INTO individual_grants(user_id,permission_id)
          SELECT ?,id FROM permissions WHERE permission_key='letter.read_history'
          """,
          actor.id());
    }

    LetterLifecycle.DecisionResult review(
        Actor actor, LetterService.Detail letter, Decision decision, Content changes) {
      return tx(
          () ->
              lifecycle.decide(
                  actor,
                  letter.id(),
                  decision,
                  letter.currentStepId(),
                  letter.currentRevisionId(),
                  changes,
                  null));
    }

    void rejectLegacy(Actor actor, LetterService.Detail letter) {
      tx(
          () ->
              lifecycle.decide(
                  actor,
                  letter.id(),
                  WorkflowExecution.Decision.REJECT,
                  letter.currentStepId(),
                  letter.currentRevisionId(),
                  null,
                  "Rejected"));
    }

    <T> T race(Supplier<T> winner, Supplier<?> contender, Class<? extends Throwable> expected)
        throws Exception {
      try (var threads = Executors.newSingleThreadExecutor()) {
        var pid = new CompletableFuture<Integer>();
        var result = new CompletableFuture<Future<?>>();
        T committed =
            tx(
                () -> {
                  T value = winner.get();
                  result.complete(
                      threads.submit(
                          () ->
                              tx(
                                  () -> {
                                    pid.complete(
                                        jdbc.queryForObject(
                                            "SELECT pg_backend_pid()", Integer.class));
                                    return contender.get();
                                  })));
                  try {
                    int blocked = pid.get(2, TimeUnit.SECONDS);
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                    while (!Boolean.TRUE.equals(
                        jdbc.queryForObject(
                            "SELECT pg_backend_pid()=ANY(pg_blocking_pids(?))",
                            Boolean.class,
                            blocked))) {
                      if (System.nanoTime() >= deadline)
                        fail("Contender did not block on the winning transaction");
                      Thread.sleep(10);
                    }
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(e);
                  } catch (ExecutionException | TimeoutException e) {
                    throw new AssertionError(e);
                  }
                  return value;
                });
        var failed =
            assertThrows(ExecutionException.class, () -> result.join().get(5, TimeUnit.SECONDS));
        assertInstanceOf(expected, failed.getCause());
        return committed;
      }
    }

    private Actor account(UUID unit, UUID role) {
      UUID id = UUID.randomUUID();
      jdbc.update(
          """
          INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
          VALUES(?,?,?,?,?,'fixture','ACTIVE',false)
          """,
          id,
          role,
          unit,
          "u-" + id,
          "Author");
      return new Actor(id, 0);
    }
  }
}
