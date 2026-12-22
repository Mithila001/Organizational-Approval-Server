package com.oas.server.orchestration;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.media.MediaProblem;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.EffectiveAuthority;
import com.oas.server.workflow.definition.WorkflowEligibility;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.definition.WorkflowGraph.Type;
import com.oas.server.workflow.execution.GraphExecution;
import com.oas.server.workflow.execution.GraphExecution.Position;
import com.oas.server.workflow.execution.GraphExecution.Receipt;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GraphLetterActions {
  private static final ErrorDefinition WORKFLOW_UNAVAILABLE =
      conflictDefinition("WORKFLOW_UNAVAILABLE", "The workflow is currently unavailable.");
  private static final ErrorDefinition RESUBMISSION_UNAVAILABLE =
      conflictDefinition(
          "RESUBMISSION_UNAVAILABLE", "The configured resubmission destination is unavailable.");
  private static final ErrorDefinition NO_AVAILABLE_ENTRY =
      conflictDefinition(
          "NO_AVAILABLE_ENTRY", "No entry is currently available for this workflow.");
  private static final ErrorDefinition ENTRY_REQUIRED =
      conflictDefinition("ENTRY_REQUIRED", "Choose an available entry before submitting.");
  private static final ErrorDefinition ENTRY_UNAVAILABLE =
      conflictDefinition("ENTRY_UNAVAILABLE", "The selected entry is unavailable.");
  private static final ErrorDefinition STALE_REVISION =
      conflictDefinition(
          "STALE_REVISION", "The Letter revision has changed. Review the current version.");
  private static final ErrorDefinition TASK_ALREADY_COMPLETED =
      conflictDefinition("TASK_ALREADY_COMPLETED", "This task has already been completed.");

  private record Task(
      UUID checkpoint,
      UUID revision,
      UUID role,
      Type type,
      boolean editable,
      boolean assigned,
      String state,
      Set<Action> actions) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader authority;
  private final ReasonPolicyService reasons;
  private final LetterService letters;
  private final GraphExecution execution;
  private final AuditWriter audit;

  public GraphLetterActions(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader authority,
      ReasonPolicyService reasons,
      LetterService letters,
      GraphExecution execution,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.authority = authority;
    this.reasons = reasons;
    this.letters = letters;
    this.execution = execution;
    this.audit = audit;
  }

  public record Entry(UUID id, String label, boolean available) {}

  private record Admission(UUID version, boolean available) {}

  private record Source(UUID letter, UUID revision, UUID version, String policy) {}

  @Transactional
  public LetterService.GraphDraft createDraft(Actor actor, UUID workflow, Content content) {
    requireActor(actor, "letter.read", "letter.create");
    var admission = admission(workflow);
    if (!admission.available() || findEntries(admission.version(), actor.id()).isEmpty())
      throw MediaProblem.missing();
    return letters.createGraphDraft(actor, workflow, content);
  }

  @Transactional
  public LetterService.GraphDraft saveDraft(
      Actor actor, UUID letter, long expectedVersion, Content content) {
    requireActor(actor, "letter.read", "letter.edit");
    UUID workflow = ownedDraftWorkflow(actor.id(), letter);
    lockDraft(actor.id(), letter, workflow);
    return letters.saveGraphDraft(actor, letter, workflow, expectedVersion, content);
  }

  @Transactional
  public List<Entry> entries(Actor actor, UUID workflow) {
    requireActor(actor, "letter.read", "letter.create", "letter.submit");
    var admission = admission(workflow);
    if (admission.version() == null) return List.of();
    var entries = findEntries(admission.version(), actor.id());
    return admission.available()
        ? entries
        : entries.stream().map(entry -> new Entry(entry.id(), entry.label(), false)).toList();
  }

  @Transactional
  public void deleteDraft(Actor actor, UUID letter, long expectedVersion) {
    requireActor(actor, "letter.read", "letter.delete_draft");
    UUID workflow = ownedDraftWorkflow(actor.id(), letter);
    lockDraft(actor.id(), letter, workflow);
    audit.letterEvent(
        actor.id(),
        "letter.delete_draft",
        "letter",
        letter,
        null,
        audit.actorSnapshot(actor.id()),
        "{}",
        letter);
    letters.deleteGraphDraft(actor, letter, expectedVersion);
  }

  @Transactional
  public LetterService.GraphDraft resubmitDraft(Actor actor, UUID letter, UUID revision) {
    requireActor(actor, "letter.read", "letter.create", "letter.submit", "letter.resubmit");
    UUID workflow =
        jdbc
            .query(
                "SELECT workflow_id FROM letters WHERE id=? AND final_outcome IS NOT NULL AND workflow_id IS NOT NULL",
                (rs, n) -> rs.getObject(1, UUID.class),
                letter)
            .stream()
            .findFirst()
            .orElseThrow(MediaProblem::missing);
    lock("SELECT id FROM workflows WHERE id=? FOR UPDATE", workflow);
    var source =
        jdbc.queryForObject(
            """
        SELECT i.version_id,v.resubmission_policy FROM workflow_instances i
        JOIN workflow_versions v ON v.id=i.version_id WHERE i.letter_id=?
        """,
            (rs, n) -> new Source(letter, revision, rs.getObject(1, UUID.class), rs.getString(2)),
            letter);
    var eligibility = admission(workflow, source);
    var content = letters.readableGraphRevision(actor, letter, revision);
    if (!eligibility.available()
        || findEntries(eligibility.version(), actor.id()).stream().noneMatch(Entry::available))
      throw conflict("RESUBMISSION_UNAVAILABLE");
    var draft = letters.createGraphResubmission(actor, workflow, letter, content, source.policy());
    audit.letterEvent(
        actor.id(),
        "letter.resubmit",
        "letter",
        draft.id(),
        null,
        audit.actorSnapshot(actor.id()),
        "{}",
        draft.id());
    return draft;
  }

  @Transactional
  public Receipt submit(
      Actor actor, UUID letter, long expectedVersion, UUID requestedEntry, String rawReason) {
    requireActor(actor, "letter.read", "letter.create", "letter.submit");
    UUID workflow = ownedDraftWorkflow(actor.id(), letter);
    lock("SELECT id FROM workflows WHERE id=? FOR UPDATE", workflow);
    var source = draftSource(letter);
    var admission = admission(workflow, source);
    if (!admission.available())
      throw conflict(source == null ? "WORKFLOW_UNAVAILABLE" : "RESUBMISSION_UNAVAILABLE");
    if (source != null) {
      requireActor(actor, "letter.resubmit");
      letters.readableGraphRevision(actor, source.letter(), source.revision());
    }
    lockDraft(actor.id(), letter, workflow);

    var entries =
        findEntries(admission.version(), actor.id()).stream().filter(Entry::available).toList();
    if (entries.isEmpty()) throw conflict("NO_AVAILABLE_ENTRY");
    if (requestedEntry == null && entries.size() != 1) throw conflict("ENTRY_REQUIRED");
    UUID checkpoint = requestedEntry == null ? entries.getFirst().id() : requestedEntry;
    if (entries.stream().noneMatch(entry -> entry.id().equals(checkpoint)))
      throw conflict("ENTRY_UNAVAILABLE");

    String reason = reasons.check("letter.submit", rawReason);
    var revision = letters.snapshotGraphDraft(actor, letter, expectedVersion);
    var position = execution.start(workflow, admission.version(), letter);
    UUID task = execution.createTask(position, checkpoint, Type.ENTRY, revision.id());
    var receipt =
        advance(actor, position, task, checkpoint, revision, revision.id(), Action.SUBMIT, reason);
    letters.removeDraft(letter);
    return receipt;
  }

  @Transactional
  public List<Entry> draftEntries(Actor actor, UUID letter) {
    requireActor(actor, "letter.read", "letter.create", "letter.submit");
    UUID workflow = ownedDraftWorkflow(actor.id(), letter);
    var source = draftSource(letter);
    if (source != null) {
      requireActor(actor, "letter.resubmit");
      letters.readableGraphRevision(actor, source.letter(), source.revision());
    }
    var eligibility = admission(workflow, source);
    lockDraft(actor.id(), letter, workflow);
    if (eligibility.version() == null) return List.of();
    var entries = findEntries(eligibility.version(), actor.id());
    return eligibility.available()
        ? entries
        : entries.stream().map(entry -> new Entry(entry.id(), entry.label(), false)).toList();
  }

  private Source draftSource(UUID letter) {
    return jdbc
        .query(
            """
        SELECT l.source_letter_id,l.source_revision_id,i.version_id,d.resubmission_policy
        FROM letters l JOIN letter_drafts d ON d.letter_id=l.id
        JOIN workflow_instances i ON i.letter_id=l.source_letter_id
        WHERE l.id=? AND l.source_relationship='RESUBMISSION'
        """,
            (rs, n) ->
                new Source(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    rs.getString(4)),
            letter)
        .stream()
        .findFirst()
        .orElse(null);
  }

  private Admission admission(UUID workflow) {
    return admission(workflow, null);
  }

  private Admission admission(UUID workflow, Source source) {
    var rows =
        jdbc.query(
            """
        SELECT current_version_id,suspended_at IS NULL AND terminated_at IS NULL AND mode='OPEN'
        FROM workflows WHERE id=? FOR UPDATE
        """,
            (rs, n) -> new Admission(rs.getObject(1, UUID.class), rs.getBoolean(2)),
            workflow);
    if (rows.isEmpty()) throw MediaProblem.missing();
    Admission row = rows.getFirst();
    boolean pinned = source != null && "SOURCE".equals(source.policy());
    UUID version = pinned ? source.version() : row.version();
    boolean versionOpen =
        version != null
            && Boolean.TRUE.equals(
                jdbc.queryForObject(
                    """
        SELECT lifecycle='PUBLISHED' AND suspended_at IS NULL AND (NOT ? OR source_admission)
        FROM workflow_versions WHERE id=? AND workflow_id=? FOR UPDATE
        """,
                    Boolean.class,
                    pinned,
                    version,
                    workflow));
    return new Admission(version, row.available() && versionOpen);
  }

  private UUID ownedDraftWorkflow(UUID actor, UUID letter) {
    return jdbc
        .query(
            """
        SELECT workflow_id FROM letters WHERE id=? AND author_user_id=?
          AND creation_kind='HUMAN_DRAFT'
        """,
            (rs, n) -> rs.getObject(1, UUID.class),
            letter,
            actor)
        .stream()
        .findFirst()
        .orElseThrow(MediaProblem::missing);
  }

  private void lockDraft(UUID actor, UUID letter, UUID workflow) {
    if (jdbc.query(
            """
        SELECT l.id FROM letters l JOIN letter_drafts d ON d.letter_id=l.id
        WHERE l.id=? AND l.workflow_id=? AND l.author_user_id=? AND l.current_revision_id IS NULL
        FOR UPDATE OF l,d
        """,
            (rs, n) -> rs.getObject(1, UUID.class),
            letter,
            workflow,
            actor)
        .isEmpty()) throw MediaProblem.missing();
  }

  private List<Entry> findEntries(UUID version, UUID actor) {
    return jdbc.query(
        """
        WITH RECURSIVE required(checkpoint_id,capability) AS (
          SELECT id,'letter.read' FROM workflow_checkpoints
            WHERE version_id=? AND checkpoint_type IN ('ENTRY','HUMAN')
          UNION ALL SELECT id,'letter.create' FROM workflow_checkpoints
            WHERE version_id=? AND checkpoint_type='ENTRY'
          UNION ALL SELECT id,'letter.edit' FROM workflow_checkpoints WHERE version_id=? AND editing_enabled
          UNION ALL SELECT checkpoint_id,'letter.'||lower(action_kind) FROM workflow_checkpoint_actions
            WHERE version_id=?
        ), eligible AS (
          SELECT c.id,s.user_id FROM workflow_checkpoints c
          JOIN workflow_staffing s ON s.checkpoint_id=c.id AND s.ended_at IS NULL
          JOIN users u ON u.id=s.user_id AND u.role_id=c.required_role_id AND u.principal_kind='ORDINARY'
          JOIN live_accounts l ON l.id=u.id AND NOT l.must_change_password
          WHERE c.version_id=? AND c.checkpoint_type IN ('ENTRY','HUMAN')
            AND NOT EXISTS(
              SELECT 1 FROM required r WHERE r.checkpoint_id=c.id AND NOT EXISTS(
                SELECT 1 FROM effective_capabilities ec WHERE ec.user_id=u.id AND ec.permission_key=r.capability))
        ), reachable(entry_id,checkpoint_id) AS (
          SELECT c.id,c.id FROM workflow_checkpoints c JOIN eligible e ON e.id=c.id
          WHERE c.version_id=? AND c.checkpoint_type='ENTRY' AND e.user_id=?
          UNION
          SELECT r.entry_id,e.destination_id FROM reachable r JOIN workflow_edges e ON e.source_id=r.checkpoint_id
          WHERE e.version_id=? AND e.destination_type='HUMAN'
        )
        SELECT c.id,c.label,bool_and(EXISTS(SELECT 1 FROM eligible e WHERE e.id=r.checkpoint_id))
        FROM reachable r JOIN workflow_checkpoints c ON c.id=r.entry_id
        GROUP BY c.id,c.label ORDER BY c.label,c.id
        """,
        (rs, n) -> new Entry(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)),
        version,
        version,
        version,
        version,
        version,
        version,
        actor,
        version);
  }

  private EffectiveAuthority requireActor(Actor actor, String... capabilities) {
    guard.acquire(false);
    var account = authority.read(actor.id());
    if (account.system()
        || !account.available()
        || account.mustChangePassword()
        || account.credentialVersion() != actor.credentialVersion()
        || !account.capabilities().containsAll(List.of(capabilities)))
      throw new com.oas.server.common.ForbiddenOperation();
    return account;
  }

  @Transactional
  public Receipt act(
      Actor actor,
      UUID letter,
      UUID taskId,
      UUID expectedRevision,
      Action action,
      Content content,
      String rawReason) {
    if (taskId == null) throw ContractProblem.invalid("taskId", "Choose a task.");
    if (expectedRevision == null)
      throw ContractProblem.invalid("expectedRevisionId", "A revision is required.");
    if (action == null) throw ContractProblem.invalid("action", "Choose an action.");
    var account = requireActor(actor, "letter.read");

    var locked = lockTask(actor, account, letter, taskId);
    var position = locked.position();
    var task = locked.task();
    if (!expectedRevision.equals(task.revision())) throw conflict("STALE_REVISION");
    if (!task.actions().contains(action) || (content != null && !task.editable()))
      throw new com.oas.server.common.ForbiddenOperation();

    String operation = "letter." + action.name().toLowerCase(Locale.ROOT);
    String reason = reasons.check(operation, rawReason);
    var revision =
        letters.snapshotGraphAction(
            actor, letter, taskId, expectedRevision, content, Instant.now());
    return advance(
        actor, position, taskId, task.checkpoint(), revision, expectedRevision, action, reason);
  }

  public record Editor(UUID task, UUID revision, UUID version, UUID instance, Long draftVersion) {}

  private record LockedTask(Position position, Task task) {}

  public Editor lockEditor(Actor actor, UUID letter, UUID task, UUID revision) {
    var account = requireActor(actor, "letter.read", "letter.edit");
    if (task == null) {
      if (revision != null) throw MediaProblem.missing();
      UUID workflow = ownedDraftWorkflow(actor.id(), letter);
      lockDraft(actor.id(), letter, workflow);
      Long version =
          jdbc.queryForObject(
              "SELECT version FROM letter_drafts WHERE letter_id=?", Long.class, letter);
      return new Editor(null, null, null, null, version);
    }
    var locked = lockTask(actor, account, letter, task);
    if (!locked.task().editable()) throw MediaProblem.missing();
    if (!locked.task().revision().equals(revision)) throw conflict("STALE_REVISION");
    return new Editor(
        task, revision, locked.position().version(), locked.position().instance(), null);
  }

  public void bindUpload(UUID file, Editor editor) {
    if (editor.task() == null) return;
    jdbc.update(
        """
        UPDATE media_files SET upload_task_id=?,expected_revision_id=?,upload_task_version_id=?,upload_instance_id=?
        WHERE id=?
        """,
        editor.task(),
        editor.revision(),
        editor.version(),
        editor.instance(),
        file);
  }

  public void requireUploadBinding(UUID file, Editor editor) {
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM media_files WHERE id=?
          AND upload_task_id IS NOT DISTINCT FROM ?::uuid AND expected_revision_id IS NOT DISTINCT FROM ?::uuid)
        """,
            Boolean.class,
            file,
            editor.task(),
            editor.revision()))) throw MediaProblem.missing();
  }

  private LockedTask lockTask(Actor actor, EffectiveAuthority account, UUID letter, UUID taskId) {
    var positions =
        jdbc.query(
            """
        SELECT i.workflow_id,i.version_id,i.group_id,i.id FROM workflow_instances i
        JOIN workflow_tasks t ON t.instance_id=i.id WHERE i.letter_id=? AND t.id=?
        """,
            (rs, n) ->
                new Position(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    letter,
                    rs.getObject(4, UUID.class)),
            letter,
            taskId);
    if (positions.isEmpty()) throw MediaProblem.missing();
    Position position = positions.getFirst();
    boolean identityAvailable =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT suspended_at IS NULL AND terminated_at IS NULL FROM workflows WHERE id=? FOR UPDATE",
                Boolean.class,
                position.workflow()));
    boolean versionAvailable =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT suspended_at IS NULL AND lifecycle='PUBLISHED' FROM workflow_versions WHERE id=? FOR UPDATE",
                Boolean.class,
                position.version()));
    lock("SELECT id FROM execution_groups WHERE id=? FOR UPDATE", position.group());
    lock("SELECT id FROM letters WHERE id=? FOR UPDATE", letter);
    lock("SELECT id FROM workflow_instances WHERE id=? FOR UPDATE", position.instance());

    Task task =
        jdbc.queryForObject(
            """
        SELECT t.checkpoint_id,t.input_revision_id,c.required_role_id,c.checkpoint_type,
          c.editing_enabled,EXISTS(SELECT 1 FROM workflow_staffing s
            WHERE s.checkpoint_id=c.id AND s.user_id=? AND s.ended_at IS NULL),
          t.state,ARRAY(SELECT a.action_kind FROM workflow_checkpoint_actions a WHERE a.checkpoint_id=c.id)
        FROM workflow_tasks t JOIN workflow_checkpoints c ON c.id=t.checkpoint_id
        WHERE t.id=? FOR UPDATE OF t
        """,
            (rs, n) ->
                new Task(
                    rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class),
                    Type.valueOf(rs.getString(4)),
                    rs.getBoolean(5),
                    rs.getBoolean(6),
                    rs.getString(7),
                    Arrays.stream((String[]) rs.getArray(8).getArray())
                        .map(Action::valueOf)
                        .collect(Collectors.toSet())),
            actor.id(),
            taskId);
    var required =
        WorkflowEligibility.requiredCapabilities(task.type(), task.actions(), task.editable());
    if (!task.assigned()
        || !task.role().equals(account.roleId())
        || !account.capabilities().containsAll(required)) throw MediaProblem.missing();
    if (!"PENDING".equals(task.state())) throw conflict("TASK_ALREADY_COMPLETED");
    if (!identityAvailable || !versionAvailable) throw conflict("WORKFLOW_UNAVAILABLE");
    return new LockedTask(position, task);
  }

  private Receipt advance(
      Actor actor,
      Position position,
      UUID taskId,
      UUID checkpoint,
      LetterService.Revision revision,
      UUID expectedRevision,
      Action action,
      String reason) {
    UUID letter = position.letter();
    var destinations = execution.destinations(position.version(), checkpoint, action);
    String operation = "letter." + action.name().toLowerCase(Locale.ROOT);
    String snapshot = audit.actorSnapshot(actor.id());
    boolean ends = destinations.stream().anyMatch(d -> d.continuing() && d.type() == Type.END);
    String outcome =
        !ends
            ? null
            : switch (action) {
              case APPROVE -> "APPROVED";
              case REJECT -> "REJECTED";
              case SUBMIT, VERIFY -> "NEUTRAL";
            };
    letters.commitGraphRevision(letter, revision.id(), outcome);
    Map<UUID, GraphExecution.Fork> forks = new HashMap<>();
    for (var destination : destinations) {
      if (destination.continuing() || destination.type() != Type.HUMAN) continue;
      var fork = new GraphExecution.Fork(UUID.randomUUID(), UUID.randomUUID());
      letters.forkGraphRevision(
          position.workflow(), letter, revision.id(), actor.id(), fork.letter(), fork.revision());
      forks.put(destination.checkpoint(), fork);
    }
    var receipt =
        execution.advance(
            position,
            taskId,
            expectedRevision,
            revision.id(),
            actor.id(),
            action,
            reason,
            snapshot,
            destinations,
            outcome == null ? "ACTIVE" : outcome,
            forks);
    audit.letterEvent(
        actor.id(),
        operation,
        "letter",
        letter,
        reason,
        snapshot,
        "{\"taskId\":\"" + taskId + "\"}",
        letter);
    return receipt;
  }

  private void lock(String sql, UUID id) {
    jdbc.queryForObject(sql, UUID.class, id);
  }

  private static ContractProblem conflict(String code) {
    var definition =
        switch (code) {
          case "WORKFLOW_UNAVAILABLE" -> WORKFLOW_UNAVAILABLE;
          case "RESUBMISSION_UNAVAILABLE" -> RESUBMISSION_UNAVAILABLE;
          case "NO_AVAILABLE_ENTRY" -> NO_AVAILABLE_ENTRY;
          case "ENTRY_REQUIRED" -> ENTRY_REQUIRED;
          case "ENTRY_UNAVAILABLE" -> ENTRY_UNAVAILABLE;
          case "STALE_REVISION" -> STALE_REVISION;
          case "TASK_ALREADY_COMPLETED" -> TASK_ALREADY_COMPLETED;
          default -> throw new IllegalArgumentException("Unsupported Letter action conflict");
        };
    return new ContractProblem(definition);
  }

  private static ErrorDefinition conflictDefinition(String code, String detail) {
    return new ErrorDefinition(
        code,
        org.springframework.http.HttpStatus.CONFLICT,
        ErrorDefinition.FailureKind.EXPECTED,
        detail);
  }
}
