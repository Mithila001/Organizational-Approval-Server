package com.oas.server.workspace;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.letter.LetterAccessPolicy;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.media.MediaProblem;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Personal read models. All content predicates come from the same committed-revision grants. */
@Service
// READ_COMMITTED rechecks authority after a potentially blocking advisory-lock statement.
@Transactional
public class WorkspaceReader {
  private static final ErrorDefinition DEFAULT_WORKFLOW_UNAVAILABLE =
      new ErrorDefinition(
          "DEFAULT_WORKFLOW_UNAVAILABLE",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Choose a workflow available to your account.");

  public enum Kind {
    DRAFT,
    HUMAN_TASK,
    ACKNOWLEDGEMENT
  }

  public enum Availability {
    AVAILABLE,
    WORKFLOW_SUSPENDED,
    VERSION_SUSPENDED,
    ADMISSION_CLOSED,
    COVERAGE_UNAVAILABLE,
    CAPABILITY_UNAVAILABLE,
    SOURCE_UNAVAILABLE,
    WORKFLOW_TERMINATED
  }

  public enum Relationship {
    created,
    reviewed,
    received
  }

  public enum State {
    DRAFT,
    ACTIVE,
    APPROVED,
    REJECTED,
    NEUTRAL,
    TERMINATED
  }

  @io.swagger.v3.oas.annotations.media.Schema(name = "PersonalWorkspace")
  public record Workspace(
      UUID id,
      String name,
      UUID currentVersionId,
      boolean historyOnly,
      boolean hasDocumentAccess,
      Availability availability,
      long outstandingResponsibilities,
      String queueUrl,
      String lettersUrl,
      String entriesUrl) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "DefaultWorkflowPreference")
  public record DefaultWorkflowPreference(UUID defaultWorkflowId, String defaultWorkflowName) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkspaceResponsibility")
  public record Work(
      UUID id,
      Kind kind,
      UUID letterId,
      UUID workflowId,
      String workflowName,
      UUID versionId,
      String responsibilityLabel,
      String title,
      Instant createdAt,
      Instant updatedAt,
      Availability availability,
      String unavailableReason,
      List<String> allowedActions,
      boolean inherited,
      UUID deliveryId,
      UUID visibleRevisionId,
      Long draftVersion,
      String detailUrl) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkspaceCounts")
  public record Counts(long total, long drafts, long humanTasks, long acknowledgements) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkspaceLetter")
  public record Letter(
      UUID id,
      UUID workflowId,
      String workflowName,
      String title,
      State state,
      Instant createdAt,
      Instant updatedAt,
      UUID visibleRevisionId,
      Long draftVersion,
      List<Relationship> relationships,
      String detailUrl,
      String deliveriesUrl) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "DeliveryReceipt")
  public record Receipt(
      UUID id,
      UUID letterId,
      UUID workflowId,
      UUID versionId,
      String responsibilityLabel,
      String referenceMode,
      String acknowledgementMode,
      UUID deliveredRevisionId,
      String deliveredState,
      Instant deliveredAt,
      UUID acknowledgementId,
      Instant acknowledgedAt,
      UUID visibleRevisionId,
      String visibleState,
      String detailUrl) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "DeliveryDetail")
  public record DeliveryDetail(Receipt delivery, LetterService.RevisionDetail content) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "LetterHistoryEvent")
  public record HistoryEvent(
      UUID id,
      String event,
      UUID revisionId,
      UUID actorId,
      Instant occurredAt,
      UUID deliveryId,
      UUID fromCheckpointId,
      UUID toCheckpointId,
      String state) {}

  /* This is the set-based equivalent of GraphLetterActions.findEntries/WorkflowEligibility:
  live account + exact role + every required capability; coverage follows every HUMAN edge.
  Suspension changes availability, never ownership of a responsibility or historical grant. */
  private static final String WORK_CTES =
      """
      , eligible_staff AS (
        SELECT DISTINCT c.id,c.version_id,c.checkpoint_type,s.user_id
        FROM workflow_checkpoints c JOIN workflow_versions v ON v.id=c.version_id
        JOIN workflows workflow ON workflow.id=v.workflow_id
        JOIN workflow_staffing s ON s.checkpoint_id=c.id AND s.ended_at IS NULL
        JOIN users u ON u.id=s.user_id AND u.role_id=c.required_role_id
          AND u.principal_kind='ORDINARY'
        JOIN live_accounts a ON a.id=u.id AND NOT a.must_change_password
        WHERE v.definition_format='DAG' AND v.lifecycle='PUBLISHED'
          AND (workflow.current_version_id=v.id OR v.source_admission OR EXISTS(
            SELECT 1 FROM workflow_instances i WHERE i.version_id=v.id AND i.state IN ('ACTIVE','FINISHING')))
          AND c.checkpoint_type IN ('ENTRY','HUMAN','PASSIVE_DELIVERY')
          AND EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='letter.read')
          AND (c.checkpoint_type<>'ENTRY' OR EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='letter.create'))
          AND (NOT c.editing_enabled OR EXISTS(SELECT 1 FROM effective_capabilities p
            WHERE p.user_id=u.id AND p.permission_key='letter.edit'))
          AND (c.checkpoint_type<>'PASSIVE_DELIVERY' OR c.acknowledgement_mode<>'PERSONAL'
            OR EXISTS(SELECT 1 FROM effective_capabilities p
              WHERE p.user_id=u.id AND p.permission_key='letter.acknowledge'))
          AND NOT EXISTS(SELECT 1 FROM workflow_checkpoint_actions ca WHERE ca.checkpoint_id=c.id
            AND NOT EXISTS(SELECT 1 FROM effective_capabilities p
              WHERE p.user_id=u.id AND p.permission_key='letter.'||lower(ca.action_kind)))
      ), entry_reach(entry_id,checkpoint_id) AS (
        SELECT c.id,c.id FROM eligible_staff c JOIN principal p ON p.id=c.user_id
          WHERE c.checkpoint_type='ENTRY'
        UNION
        SELECT r.entry_id,e.destination_id FROM entry_reach r
          JOIN workflow_edges e ON e.source_id=r.checkpoint_id AND e.destination_type='HUMAN'
      ), available_entries AS (
        SELECT c.version_id,r.entry_id,
          bool_and(EXISTS(SELECT 1 FROM eligible_staff e WHERE e.id=r.checkpoint_id)) AS covered
        FROM entry_reach r JOIN workflow_checkpoints c ON c.id=r.entry_id
        GROUP BY c.version_id,r.entry_id
      ), draft_work AS (
        SELECT l.id,'DRAFT'::text AS kind,l.id AS letter_id,l.workflow_id,w.name AS workflow_name,
          v.id AS version_id,'Draft'::text AS label,l.title,l.created_at,l.updated_at,
          CASE WHEN w.terminated_at IS NOT NULL THEN 'WORKFLOW_TERMINATED'
            WHEN w.suspended_at IS NOT NULL THEN 'WORKFLOW_SUSPENDED'
            WHEN v.suspended_at IS NOT NULL THEN 'VERSION_SUSPENDED'
            WHEN w.mode<>'OPEN' OR v.id IS NULL OR v.lifecycle<>'PUBLISHED'
              OR (d.resubmission_policy='SOURCE' AND NOT v.source_admission) THEN 'ADMISSION_CLOSED'
            WHEN NOT EXISTS(SELECT 1 FROM effective_capabilities e JOIN principal p ON p.id=e.user_id
                WHERE e.permission_key='letter.create')
              OR NOT EXISTS(SELECT 1 FROM effective_capabilities e JOIN principal p ON p.id=e.user_id
                WHERE e.permission_key='letter.submit') THEN 'CAPABILITY_UNAVAILABLE'
            WHEN raw.source_relationship='RESUBMISSION' AND (
              NOT EXISTS(SELECT 1 FROM effective_capabilities e JOIN principal p ON p.id=e.user_id
                WHERE e.permission_key='letter.resubmit')
              OR NOT EXISTS(SELECT 1 FROM visible a WHERE a.letter_id=raw.source_letter_id
                AND a.revision_id=raw.source_revision_id)) THEN 'SOURCE_UNAVAILABLE'
            WHEN NOT EXISTS(SELECT 1 FROM available_entries e WHERE e.version_id=v.id AND e.covered)
              THEN 'COVERAGE_UNAVAILABLE' ELSE 'AVAILABLE' END AS availability,
          false AS inherited,NULL::uuid AS delivery_id,NULL::uuid AS revision_id,l.draft_version,
          ARRAY(SELECT CASE e.permission_key WHEN 'letter.edit' THEN 'SAVE'
            WHEN 'letter.delete_draft' THEN 'DELETE' END
            FROM effective_capabilities e JOIN principal p ON p.id=e.user_id
            WHERE e.permission_key IN ('letter.edit','letter.delete_draft')
            ORDER BY e.permission_key) AS permitted_actions
        FROM visible_letters l JOIN letters raw ON raw.id=l.id
        JOIN letter_drafts d ON d.letter_id=l.id JOIN workflows w ON w.id=l.workflow_id
        LEFT JOIN workflow_instances source ON source.letter_id=raw.source_letter_id
        LEFT JOIN workflow_versions v ON v.id=CASE WHEN d.resubmission_policy='SOURCE'
          THEN source.version_id ELSE w.current_version_id END
        WHERE l.creator AND l.revision_id IS NULL
      ), human_work AS (
        SELECT t.id,'HUMAN_TASK'::text AS kind,l.id AS letter_id,l.workflow_id,w.name AS workflow_name,
          t.version_id,c.label,l.title,t.created_at,l.updated_at,
          CASE WHEN w.terminated_at IS NOT NULL THEN 'WORKFLOW_TERMINATED'
            WHEN w.suspended_at IS NOT NULL THEN 'WORKFLOW_SUSPENDED'
            WHEN v.suspended_at IS NOT NULL THEN 'VERSION_SUSPENDED'
            WHEN v.lifecycle<>'PUBLISHED' THEN 'ADMISSION_CLOSED' ELSE 'AVAILABLE' END AS availability,
          l.creation_kind='SYSTEM_DERIVED' AS inherited,NULL::uuid AS delivery_id,
          t.input_revision_id AS revision_id,NULL::bigint AS draft_version,
          ARRAY(SELECT a.action_kind FROM workflow_checkpoint_actions a
            WHERE a.checkpoint_id=t.checkpoint_id ORDER BY a.action_kind) AS permitted_actions
        FROM visible_letters l JOIN workflow_tasks t ON t.letter_id=l.id AND t.state='PENDING'
        JOIN workflow_checkpoints c ON c.id=t.checkpoint_id JOIN workflow_versions v ON v.id=t.version_id
        JOIN workflows w ON w.id=l.workflow_id WHERE l.reviewer
      ), acknowledgement_work AS (
        SELECT a.id,'ACKNOWLEDGEMENT'::text AS kind,
          CASE WHEN delivery.reference_mode IS NOT NULL THEN l.id END AS letter_id,
          v.workflow_id,w.name AS workflow_name,d.version_id,c.label,
          CASE WHEN delivery.reference_mode IS NOT NULL THEN r.title END AS title,
          delivery.delivered_at AS created_at,delivery.delivered_at AS updated_at,
          'AVAILABLE'::text AS availability,false AS inherited,
          CASE WHEN delivery.reference_mode IS NOT NULL THEN d.id END AS delivery_id,
          CASE WHEN delivery.reference_mode IS NOT NULL THEN r.id END AS revision_id,
          NULL::bigint AS draft_version,ARRAY['ACKNOWLEDGE']::text[] AS permitted_actions
        FROM workflow_personal_acknowledgements a JOIN principal p ON p.id=a.user_id
        JOIN workflow_dispatches d ON d.id=a.dispatch_id AND d.state='COMPLETED'
        JOIN workflow_deliveries delivery ON delivery.dispatch_id=d.id
        JOIN workflow_delivery_recipients recipient ON recipient.dispatch_id=d.id
          AND recipient.user_id=a.user_id AND recipient.outcome='DELIVERED'
        JOIN workflow_versions v ON v.id=d.version_id JOIN workflows w ON w.id=v.workflow_id
        JOIN workflow_checkpoints c ON c.id=d.destination_id
        LEFT JOIN visible_letters l ON l.id=d.letter_id
        LEFT JOIN letter_revisions r ON r.id=CASE WHEN delivery.reference_mode='SNAPSHOT'
          THEN d.source_revision_id ELSE l.revision_id END AND l.id IS NOT NULL
        WHERE a.acknowledged_at IS NULL AND EXISTS(SELECT 1 FROM effective_capabilities e
          WHERE e.user_id=p.id AND e.permission_key='letter.acknowledge')
          AND (delivery.reference_mode IS NULL OR l.id IS NOT NULL)
      ), work AS (
        SELECT * FROM draft_work UNION ALL SELECT * FROM human_work
        UNION ALL SELECT * FROM acknowledgement_work
      )
      """;

  private static final String WORKSPACE_CTES =
      LetterAccessPolicy.visibleCtes()
          + WORK_CTES
          + """
        , membership AS (
          SELECT DISTINCT v.workflow_id FROM eligible_staff s JOIN principal p ON p.id=s.user_id
            JOIN workflow_versions v ON v.id=s.version_id
          UNION SELECT workflow_id FROM visible_letters
          UNION SELECT workflow_id FROM work
          UNION SELECT v.workflow_id FROM workflow_delivery_recipients r
            JOIN principal p ON p.id=r.user_id JOIN workflow_dispatches d ON d.id=r.dispatch_id
            JOIN workflow_versions v ON v.id=d.version_id
            JOIN workflow_deliveries receipt ON receipt.dispatch_id=d.id
            WHERE r.outcome='DELIVERED' AND d.state='COMPLETED' AND receipt.reference_mode IS NULL
        ), catalogue AS (
          SELECT w.id,w.name,w.current_version_id,
            NOT EXISTS(SELECT 1 FROM work q WHERE q.workflow_id=w.id)
              AND NOT EXISTS(SELECT 1 FROM eligible_staff s JOIN principal p ON p.id=s.user_id
                JOIN workflow_versions v ON v.id=s.version_id WHERE v.workflow_id=w.id) AS history_only,
            EXISTS(SELECT 1 FROM visible_letters l WHERE l.workflow_id=w.id) AS document_access,
            CASE WHEN w.terminated_at IS NOT NULL THEN 'WORKFLOW_TERMINATED'
              WHEN w.suspended_at IS NOT NULL THEN 'WORKFLOW_SUSPENDED'
              WHEN EXISTS(SELECT 1 FROM work q WHERE q.workflow_id=w.id AND q.availability='AVAILABLE')
                THEN 'AVAILABLE'
              WHEN EXISTS(SELECT 1 FROM work q WHERE q.workflow_id=w.id)
                THEN (SELECT q.availability FROM work q WHERE q.workflow_id=w.id ORDER BY q.id LIMIT 1)
              WHEN current_version.suspended_at IS NOT NULL THEN 'VERSION_SUSPENDED'
              WHEN w.mode<>'OPEN' OR w.current_version_id IS NULL THEN 'ADMISSION_CLOSED'
              WHEN EXISTS(SELECT 1 FROM available_entries e WHERE e.version_id=w.current_version_id)
                AND NOT EXISTS(SELECT 1 FROM available_entries e WHERE e.version_id=w.current_version_id AND e.covered)
                THEN 'COVERAGE_UNAVAILABLE'
              ELSE 'AVAILABLE' END AS availability,
            (SELECT count(*) FROM work q WHERE q.workflow_id=w.id) AS outstanding,
            EXISTS(SELECT 1 FROM available_entries e WHERE e.version_id=w.current_version_id) AS entries
          FROM workflows w JOIN membership m ON m.workflow_id=w.id
          LEFT JOIN workflow_versions current_version ON current_version.id=w.current_version_id
        )
        """;

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final LetterService letters;

  public WorkspaceReader(JdbcTemplate jdbc, AuthorizationGuard guard, LetterService letters) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.letters = letters;
  }

  public PageResult<Workspace> workspaces(Actor actor, ListQuery query, String sort) {
    authorize(actor);
    String ctes = WORKSPACE_CTES;
    String scope = " FROM catalogue c WHERE c.name ILIKE ? ESCAPE '!'";
    var args = args(actor);
    args.add(query.literalSubstring());
    long total = count(ctes, scope, args);
    String order =
        query.orderBy(sort, Map.of("name", "c.name", "outstanding", "c.outstanding"), "c.id");
    page(args, query);
    var items =
        jdbc.query(
            ctes + "SELECT c.*" + scope + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            (rs, n) -> {
              UUID id = rs.getObject("id", UUID.class);
              boolean documents = rs.getBoolean("document_access");
              return new Workspace(
                  id,
                  rs.getString("name"),
                  rs.getObject("current_version_id", UUID.class),
                  rs.getBoolean("history_only"),
                  documents,
                  Availability.valueOf(rs.getString("availability")),
                  rs.getLong("outstanding"),
                  "/api/v1/me/work-queue?workflowId=" + id,
                  documents ? "/api/v1/letters?workflowId=" + id : null,
                  rs.getBoolean("entries") ? "/api/v1/me/workspaces/" + id + "/entries" : null);
            },
            args.toArray());
    return PageResult.of(items, query, total);
  }

  /** Resolve the saved preference with the identical membership rules as the catalogue. */
  public DefaultWorkflowPreference defaultWorkflow(Actor actor) {
    authorize(actor);
    UUID id = lockDefaultWorkflow(actor);
    if (id == null) return new DefaultWorkflowPreference(null, null);
    var preference = eligibleDefault(actor, id);
    if (preference == null) {
      jdbc.update("UPDATE users SET default_workflow_id=NULL WHERE id=?", actor.id());
      return new DefaultWorkflowPreference(null, null);
    }
    return preference;
  }

  public DefaultWorkflowPreference setDefaultWorkflow(Actor actor, UUID workflowId) {
    authorize(actor);
    lockDefaultWorkflow(actor);
    var preference =
        workflowId == null
            ? new DefaultWorkflowPreference(null, null)
            : eligibleDefault(actor, workflowId);
    if (preference == null) throw new ContractProblem(DEFAULT_WORKFLOW_UNAVAILABLE);
    jdbc.update("UPDATE users SET default_workflow_id=? WHERE id=?", workflowId, actor.id());
    return preference;
  }

  private UUID lockDefaultWorkflow(Actor actor) {
    return jdbc.queryForObject(
        "SELECT default_workflow_id FROM users WHERE id=? FOR UPDATE", UUID.class, actor.id());
  }

  private DefaultWorkflowPreference eligibleDefault(Actor actor, UUID workflowId) {
    return jdbc
        .query(
            WORKSPACE_CTES
                + "SELECT id,name FROM catalogue WHERE id=? AND availability<>'WORKFLOW_TERMINATED'",
            (rs, n) -> new DefaultWorkflowPreference(rs.getObject(1, UUID.class), rs.getString(2)),
            actor.id(),
            actor.credentialVersion(),
            workflowId)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public PageResult<Work> queue(
      Actor actor,
      UUID workflow,
      Kind kind,
      Availability availability,
      ListQuery query,
      String sort) {
    authorize(actor);
    var args = args(actor);
    String scope = queueScope(workflow, kind, availability, query, args);
    String ctes = LetterAccessPolicy.visibleCtes() + WORK_CTES;
    long total = count(ctes, scope, args);
    String order =
        query.orderBy(
            sort,
            Map.of(
                "createdAt",
                "q.created_at",
                "updatedAt",
                "q.updated_at",
                "title",
                "q.title",
                "kind",
                "q.kind"),
            "q.id");
    page(args, query);
    var items =
        jdbc.query(
            ctes + "SELECT q.*" + scope + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            WorkspaceReader::work,
            args.toArray());
    return PageResult.of(items, query, total);
  }

  public Counts counts(
      Actor actor, UUID workflow, Kind kind, Availability availability, ListQuery query) {
    authorize(actor);
    var args = args(actor);
    String scope = queueScope(workflow, kind, availability, query, args);
    return jdbc.queryForObject(
        LetterAccessPolicy.visibleCtes()
            + WORK_CTES
            + """
        SELECT count(*),count(*) FILTER (WHERE q.kind='DRAFT'),
          count(*) FILTER (WHERE q.kind='HUMAN_TASK'),count(*) FILTER (WHERE q.kind='ACKNOWLEDGEMENT')
        """
            + scope,
        (rs, n) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4)),
        args.toArray());
  }

  private static String queueScope(
      UUID workflow, Kind kind, Availability availability, ListQuery query, List<Object> args) {
    if (workflow == null)
      throw com.oas.server.common.ContractProblem.invalid("workflowId", "Choose a workflow.");
    String scope =
        " FROM work q WHERE q.workflow_id=? AND (coalesce(q.title,'') ILIKE ? ESCAPE '!'"
            + " OR q.label ILIKE ? ESCAPE '!' OR q.workflow_name ILIKE ? ESCAPE '!')";
    args.add(workflow);
    args.add(query.literalSubstring());
    args.add(query.literalSubstring());
    args.add(query.literalSubstring());
    if (kind != null) {
      scope += " AND q.kind=?";
      args.add(kind.name());
    }
    if (availability != null) {
      scope += " AND q.availability=?";
      args.add(availability.name());
    }
    return scope;
  }

  public PageResult<Letter> letters(
      Actor actor,
      UUID workflow,
      Relationship relationship,
      State state,
      Instant from,
      Instant to,
      ListQuery query,
      String sort) {
    authorize(actor);
    if (workflow == null)
      throw com.oas.server.common.ContractProblem.invalid("workflowId", "Choose a workflow.");
    if (from != null && to != null && from.isAfter(to))
      throw com.oas.server.common.ContractProblem.invalid(
          "from", "The start date must not be after the end date.");
    String scope =
        " FROM visible_letters l JOIN workflows w ON w.id=l.workflow_id"
            + " WHERE l.workflow_id=? AND l.title ILIKE ? ESCAPE '!'";
    var args = args(actor);
    args.add(workflow);
    args.add(query.literalSubstring());
    if (relationship != null)
      scope +=
          switch (relationship) {
            case created -> " AND l.creator";
            case reviewed -> " AND l.reviewed";
            case received -> " AND l.received";
          };
    if (state != null) {
      scope += " AND l.visible_state=?";
      args.add(state.name());
    }
    if (from != null) {
      scope += " AND l.created_at>=?";
      args.add(Timestamp.from(from));
    }
    if (to != null) {
      scope += " AND l.created_at<?";
      args.add(Timestamp.from(to));
    }
    String ctes = LetterAccessPolicy.visibleCtes();
    long total = count(ctes, scope, args);
    String order =
        query.orderBy(
            sort,
            Map.of(
                "createdAt",
                "l.created_at",
                "updatedAt",
                "l.updated_at",
                "title",
                "l.title",
                "state",
                "l.visible_state"),
            "l.id");
    page(args, query);
    var items =
        jdbc.query(
            ctes
                + "SELECT l.*,w.name AS workflow_name"
                + scope
                + " ORDER BY "
                + order
                + " LIMIT ? OFFSET ?",
            (rs, n) -> {
              UUID id = rs.getObject("id", UUID.class);
              var relationships = new ArrayList<Relationship>();
              if (rs.getBoolean("creator")) relationships.add(Relationship.created);
              if (rs.getBoolean("reviewed")) relationships.add(Relationship.reviewed);
              if (rs.getBoolean("received")) relationships.add(Relationship.received);
              return new Letter(
                  id,
                  rs.getObject("workflow_id", UUID.class),
                  rs.getString("workflow_name"),
                  rs.getString("title"),
                  State.valueOf(rs.getString("visible_state")),
                  instant(rs, "created_at"),
                  instant(rs, "updated_at"),
                  rs.getObject("revision_id", UUID.class),
                  rs.getObject("draft_version", Long.class),
                  List.copyOf(relationships),
                  "/api/v1/letters/" + id,
                  rs.getBoolean("received") ? "/api/v1/letters/" + id + "/deliveries" : null);
            },
            args.toArray());
    return PageResult.of(items, query, total);
  }

  private static final String RECEIPTS =
      """
      , receipt_rows AS (
        SELECT d.id,d.letter_id,v.workflow_id,d.version_id,c.label,w.reference_mode,w.acknowledgement_mode,
          d.source_revision_id,d.source_status,w.delivered_at,a.id AS acknowledgement_id,a.acknowledged_at,
          CASE WHEN w.reference_mode='SNAPSHOT' THEN d.source_revision_id ELSE l.revision_id END AS revision_id,
          CASE WHEN w.reference_mode='SNAPSHOT' THEN d.source_status ELSE l.visible_state END AS visible_state
        FROM deliveries own JOIN workflow_dispatches d ON d.id=own.id
        JOIN workflow_deliveries w ON w.dispatch_id=d.id JOIN workflow_versions v ON v.id=d.version_id
        JOIN workflow_checkpoints c ON c.id=d.destination_id JOIN visible_letters l ON l.id=d.letter_id
        LEFT JOIN workflow_personal_acknowledgements a ON a.dispatch_id=d.id
          AND a.user_id=(SELECT id FROM principal)
      )
      """;

  public PageResult<Receipt> deliveries(Actor actor, UUID letter, ListQuery query, String sort) {
    authorize(actor);
    new LetterAccessPolicy(jdbc).visible(actor, letter, null);
    String ctes = LetterAccessPolicy.visibleCtes() + RECEIPTS;
    String scope = " FROM receipt_rows r WHERE r.letter_id=? AND r.label ILIKE ? ESCAPE '!'";
    var args = args(actor);
    args.add(letter);
    args.add(query.literalSubstring());
    long total = count(ctes, scope, args);
    String order =
        query.orderBy(sort, Map.of("deliveredAt", "r.delivered_at", "label", "r.label"), "r.id");
    page(args, query);
    var rows =
        jdbc.query(
            ctes + "SELECT r.*" + scope + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            WorkspaceReader::receipt,
            args.toArray());
    return PageResult.of(rows, query, total);
  }

  public DeliveryDetail delivery(Actor actor, UUID letter, UUID delivery) {
    authorize(actor);
    Receipt row =
        jdbc
            .query(
                LetterAccessPolicy.visibleCtes()
                    + RECEIPTS
                    + "SELECT r.* FROM receipt_rows r WHERE r.letter_id=? AND r.id=?",
                WorkspaceReader::receipt,
                actor.id(),
                actor.credentialVersion(),
                letter,
                delivery)
            .stream()
            .findFirst()
            .orElseThrow(MediaProblem::missing);
    return new DeliveryDetail(row, letters.revision(actor, letter, row.visibleRevisionId()));
  }

  public PageResult<HistoryEvent> history(Actor actor, UUID letter, ListQuery query) {
    authorize(actor);
    new LetterAccessPolicy(jdbc).visible(actor, letter, null);
    String ctes =
        LetterAccessPolicy.visibleCtes()
            + """
        , history_events AS (
          SELECT a.id,a.letter_id,a.action_kind AS event,a.revision_id,a.actor_user_id AS actor_id,
            a.occurred_at,NULL::uuid AS delivery_id,t.checkpoint_id AS from_checkpoint_id,
            edge.destination_id AS to_checkpoint_id,
            CASE WHEN route.destination_type='END' THEN
              CASE a.action_kind WHEN 'APPROVE' THEN 'APPROVED' WHEN 'REJECT' THEN 'REJECTED'
                ELSE 'NEUTRAL' END ELSE 'ACTIVE' END AS state
          FROM review_actions a JOIN visible v ON v.letter_id=a.letter_id AND v.revision_id=a.revision_id
          JOIN context c ON c.id=a.letter_id JOIN workflow_tasks t ON t.id=a.task_id
          JOIN workflow_checkpoint_actions action ON action.checkpoint_id=t.checkpoint_id
            AND action.action_kind=a.action_kind
          JOIN workflow_primary_routes route ON route.source_id=t.checkpoint_id AND route.signal=action.signal
          JOIN workflow_edges edge ON edge.id=route.edge_id
          WHERE c.creator OR c.reviewer OR a.actor_user_id=c.viewer
            OR (c.history_policy='FULL_COMMITTED_HISTORY' AND EXISTS(
              SELECT 1 FROM participant p WHERE p.letter_id=c.id))
          UNION ALL
          SELECT d.id,d.letter_id,'DELIVERED',d.source_revision_id,NULL::uuid,d.delivered_at,d.id,
            NULL::uuid,NULL::uuid,d.source_status FROM deliveries d
          UNION ALL
          SELECT a.id,d.letter_id,'ACKNOWLEDGED',d.source_revision_id,a.user_id,a.acknowledged_at,d.id,
            NULL::uuid,NULL::uuid,d.source_status FROM deliveries d
            JOIN workflow_personal_acknowledgements a ON a.dispatch_id=d.id
            JOIN principal p ON p.id=a.user_id WHERE a.acknowledged_at IS NOT NULL
        )
        """;
    String scope = " FROM history_events h WHERE h.letter_id=? AND h.event ILIKE ? ESCAPE '!'";
    var args = args(actor);
    args.add(letter);
    args.add(query.literalSubstring());
    long total = count(ctes, scope, args);
    String order = query.orderBy("occurredAt", Map.of("occurredAt", "h.occurred_at"), "h.id");
    page(args, query);
    var items =
        jdbc.query(
            ctes + "SELECT h.*" + scope + " ORDER BY " + order + " LIMIT ? OFFSET ?",
            (rs, n) ->
                new HistoryEvent(
                    rs.getObject("id", UUID.class),
                    rs.getString("event"),
                    rs.getObject("revision_id", UUID.class),
                    rs.getObject("actor_id", UUID.class),
                    instant(rs, "occurred_at"),
                    rs.getObject("delivery_id", UUID.class),
                    rs.getObject("from_checkpoint_id", UUID.class),
                    rs.getObject("to_checkpoint_id", UUID.class),
                    rs.getString("state")),
            args.toArray());
    return PageResult.of(items, query, total);
  }

  private static Receipt receipt(ResultSet rs, int row) throws SQLException {
    UUID id = rs.getObject("id", UUID.class), letter = rs.getObject("letter_id", UUID.class);
    return new Receipt(
        id,
        letter,
        rs.getObject("workflow_id", UUID.class),
        rs.getObject("version_id", UUID.class),
        rs.getString("label"),
        rs.getString("reference_mode"),
        rs.getString("acknowledgement_mode"),
        rs.getObject("source_revision_id", UUID.class),
        rs.getString("source_status"),
        instant(rs, "delivered_at"),
        rs.getObject("acknowledgement_id", UUID.class),
        instant(rs, "acknowledged_at"),
        rs.getObject("revision_id", UUID.class),
        rs.getString("visible_state"),
        "/api/v1/letters/" + letter + "/deliveries/" + id);
  }

  private static Work work(ResultSet rs, int row) throws SQLException {
    UUID id = rs.getObject("id", UUID.class), letter = rs.getObject("letter_id", UUID.class);
    UUID delivery = rs.getObject("delivery_id", UUID.class);
    Kind kind = Kind.valueOf(rs.getString("kind"));
    Availability availability = Availability.valueOf(rs.getString("availability"));
    var actions = new ArrayList<>(List.of((String[]) rs.getArray("permitted_actions").getArray()));
    if (kind == Kind.DRAFT && availability == Availability.AVAILABLE) actions.add("SUBMIT");
    if (kind == Kind.HUMAN_TASK && availability != Availability.AVAILABLE) actions.clear();
    return new Work(
        id,
        kind,
        letter,
        rs.getObject("workflow_id", UUID.class),
        rs.getString("workflow_name"),
        rs.getObject("version_id", UUID.class),
        rs.getString("label"),
        rs.getString("title"),
        instant(rs, "created_at"),
        instant(rs, "updated_at"),
        availability,
        availability == Availability.AVAILABLE ? null : availability.name(),
        List.copyOf(actions),
        rs.getBoolean("inherited"),
        delivery,
        rs.getObject("revision_id", UUID.class),
        rs.getObject("draft_version", Long.class),
        letter == null
            ? null
            : "/api/v1/letters/" + letter + (delivery == null ? "" : "/deliveries/" + delivery));
  }

  private void authorize(Actor actor) {
    Objects.requireNonNull(actor);
    guard.acquire(false);
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM users u JOIN live_accounts a ON a.id=u.id
          WHERE u.id=? AND a.credential_version=? AND NOT a.must_change_password
            AND u.principal_kind='ORDINARY')
        """,
            Boolean.class,
            actor.id(),
            actor.credentialVersion()))) throw new com.oas.server.common.ForbiddenOperation();
  }

  private long count(String ctes, String scope, List<Object> args) {
    return jdbc.queryForObject(ctes + "SELECT count(*)" + scope, Long.class, args.toArray());
  }

  private static ArrayList<Object> args(Actor actor) {
    return new ArrayList<>(List.of(actor.id(), actor.credentialVersion()));
  }

  private static void page(List<Object> args, ListQuery query) {
    args.add(query.size());
    args.add(query.offset());
  }

  private static Instant instant(ResultSet rs, String column) throws SQLException {
    Timestamp value = rs.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }
}
