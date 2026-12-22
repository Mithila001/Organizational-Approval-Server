package com.oas.server.workflow.definition;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.CommonErrors;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AdministrativeScope.WorkflowMode;
import com.oas.server.security.EffectiveAuthority;
import com.oas.server.workflow.validation.AuthorityChangeSet.Actor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowDefinitions {
  private static final Map<String, ErrorDefinition> CONFLICT_DEFINITIONS =
      Map.ofEntries(
          Map.entry(
              "STALE_WORKFLOW",
              conflictDefinition(
                  "STALE_WORKFLOW", "The workflow has changed. Review the current version.")),
          Map.entry(
              "STALE_VERSION",
              conflictDefinition(
                  "STALE_VERSION", "The workflow has changed. Review the current version.")),
          Map.entry(
              "VERSION_IMMUTABLE",
              conflictDefinition(
                  "VERSION_IMMUTABLE", "This workflow version can no longer be edited.")),
          Map.entry(
              "MISSING_COVERAGE",
              conflictDefinition(
                  "MISSING_COVERAGE",
                  "The workflow does not have the required eligible staffing.")),
          Map.entry(
              "VERSION_UNAVAILABLE",
              conflictDefinition(
                  "VERSION_UNAVAILABLE",
                  "This workflow version is unavailable for the operation.")),
          Map.entry(
              "WORKFLOW_UNAVAILABLE",
              conflictDefinition(
                  "WORKFLOW_UNAVAILABLE", "This workflow is currently unavailable.")),
          Map.entry(
              "RESUBMISSION_UNAVAILABLE",
              conflictDefinition(
                  "RESUBMISSION_UNAVAILABLE",
                  "The configured resubmission destination is unavailable.")),
          Map.entry(
              "WORKFLOW_UNFINISHED",
              conflictDefinition(
                  "WORKFLOW_UNFINISHED", "Resolve unfinished workflow work before continuing.")),
          Map.entry(
              "WORKFLOW_TERMINATED",
              conflictDefinition("WORKFLOW_TERMINATED", "This workflow has been terminated.")),
          Map.entry(
              "WORKFLOW_NOT_FOUND",
              new ErrorDefinition(
                  "WORKFLOW_NOT_FOUND",
                  HttpStatus.NOT_FOUND,
                  ErrorDefinition.FailureKind.EXPECTED,
                  "Workflow was not found.")));

  public enum HistoryPolicy {
    PARTICIPANT_REVISIONS,
    FULL_COMMITTED_HISTORY
  }

  public enum ResubmissionPolicy {
    CURRENT,
    SOURCE
  }

  public enum ReferenceMode {
    SNAPSHOT,
    LIVE
  }

  public enum AcknowledgementMode {
    INFORMATIONAL,
    PERSONAL
  }

  public record Node(
      WorkflowGraph.Checkpoint checkpoint,
      String label,
      UUID requiredRoleId,
      boolean editingEnabled,
      ReferenceMode referenceMode,
      AcknowledgementMode acknowledgementMode,
      String recipientSelector,
      Set<UUID> occupants) {}

  public record Primary(WorkflowGraph.RouteKey route, String edgeKey) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "WorkflowDefinition")
  public record Definition(
      List<Node> nodes,
      List<WorkflowGraph.Edge> edges,
      List<Primary> primaryRoutes,
      HistoryPolicy historyPolicy,
      ResubmissionPolicy resubmissionPolicy) {}

  public record DiagnosticTarget(String type, String key, String signal, String occupantId) {}

  private record DiagnosticDefinition(
      String code, String severity, String title, String explanation) {
    static DiagnosticDefinition of(String code, String explanation) {
      return new DiagnosticDefinition(code, "ERROR", diagnosticTitle(code), explanation);
    }
  }

  public record Diagnostic(
      String code,
      String severity,
      String title,
      String explanation,
      @com.fasterxml.jackson.annotation.JsonIgnore Map<String, Object> references,
      List<DiagnosticTarget> targets) {
    public Diagnostic(
        String code, String severity, String explanation, Map<String, Object> references) {
      this(DiagnosticDefinition.of(code, explanation), references);
    }

    private Diagnostic(DiagnosticDefinition definition, Map<String, Object> references) {
      this(
          definition.code(),
          definition.severity(),
          definition.title(),
          definition.explanation(),
          references,
          diagnosticTargets(references));
    }
  }

  private static String diagnosticTitle(String code) {
    return switch (code) {
      case "MISSING_PRIMARY" -> "Continuing route required";
      case "INVALID_PRIMARY" -> "Invalid continuing route";
      case "MISSING_ENTRY" -> "Entry checkpoint required";
      case "UNREACHABLE_CHECKPOINT" -> "Checkpoint is unreachable";
      case "CYCLE" -> "Workflow contains a cycle";
      case "INVALID_EDGE", "INVALID_EDGE_KEY" -> "Connection needs correction";
      case "UNKNOWN_EDGE_ENDPOINT" -> "Connection endpoint is unavailable";
      case "SELF_EDGE" -> "Connection returns to the same checkpoint";
      case "MISSING_EDGE_SIGNAL" -> "Connection signal required";
      case "INCOMING_ENTRY_EDGE" -> "Entry checkpoint cannot have incoming connections";
      case "DUPLICATE_EDGE_KEY" -> "Connection key is duplicated";
      case "DUPLICATE_DESTINATION" -> "Duplicate connection destination";
      case "UNSUPPORTED_SIGNAL" -> "Signal is not produced by the source";
      case "INVALID_CHECKPOINT_SETTINGS" -> "Checkpoint settings are incompatible";
      case "INVALID_CHECKPOINT_ACTION" -> "Action is incompatible with checkpoint type";
      case "INELIGIBLE_OCCUPANT" -> "Staffing selection is unavailable";
      case "INVALID_CHECKPOINT_KEY" -> "Checkpoint key is invalid";
      case "DUPLICATE_CHECKPOINT" -> "Checkpoint key is duplicated";
      case "DEFINITION_LIMIT" -> "Workflow definition is too large";
      case "RECIPIENT_OUT_OF_SCOPE" -> "Recipient is outside the permitted scope";
      case "FAN_OUT_LIMIT" -> "Too many derived destinations";
      case "INSTANCE_LIMIT", "DELIVERY_LIMIT" -> "Workflow estimate exceeds its limit";
      default -> "Workflow definition needs attention";
    };
  }

  private static List<DiagnosticTarget> diagnosticTargets(Map<String, Object> references) {
    List<DiagnosticTarget> targets = new ArrayList<>();
    String checkpoint = (String) references.get("checkpoint");
    String signal = (String) references.get("signal");
    String occupant = (String) references.get("occupantId");
    if (checkpoint != null)
      targets.add(
          new DiagnosticTarget(
              occupant != null ? "STAFFING" : signal != null ? "SIGNAL" : "CHECKPOINT",
              checkpoint,
              signal,
              occupant));
    if (references.get("edge") instanceof String edge)
      targets.add(new DiagnosticTarget("EDGE", edge, null, null));
    if (references.get("field") instanceof String field)
      targets.add(new DiagnosticTarget("CONFIGURATION", field, null, null));
    if (references.get("fields") instanceof List<?> fields)
      for (Object value : fields)
        if (value instanceof String field)
          targets.add(new DiagnosticTarget("CONFIGURATION", field, null, null));
    if (references.get("checkpoints") instanceof List<?> checkpoints)
      for (Object key : checkpoints)
        if (key instanceof String value)
          targets.add(new DiagnosticTarget("CHECKPOINT", value, null, null));
    if (targets.isEmpty()) targets.add(new DiagnosticTarget("WORKFLOW", null, null, null));
    return List.copyOf(targets);
  }

  private static final class DesignProblem extends ContractProblem {
    DesignProblem(String code, String detail, Map<String, Object> references) {
      super(
          new ErrorDefinition(
              code, HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail),
          references,
          null);
    }
  }

  public record Preview(
      boolean valid, WorkflowGraph.Workload workload, List<Diagnostic> diagnostics) {}

  public record Created(UUID workflowId, UUID versionId) {}

  public record StaffingTarget(
      UUID workflowId,
      UUID versionId,
      UUID checkpointId,
      Long expectedVersion,
      Set<UUID> userIds) {}

  public record StaffingVersion(UUID versionId, long version) {}

  public record VersionDefinition(
      UUID id,
      long version,
      String lifecycle,
      Map<String, UUID> checkpointIds,
      Definition definition,
      String workflowName,
      long workflowVersion,
      Map<String, StaffingLabels> staffingLabels) {}

  public record AssignedOccupant(UUID id, String displayName, boolean eligible) {}

  public record StaffingLabels(
      UUID roleId, String roleName, List<AssignedOccupant> occupants, boolean coverageRequired) {}

  private record StaffingIdentity(String displayName, Actor actor) {}

  private record VersionRead(
      long version, String lifecycle, String workflowName, long workflowVersion) {}

  private record Assignment(UUID userId, UUID id) {}

  private record Identity(long version, boolean terminated) {}

  private record Draft(long version, String lifecycle) {}

  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader authority;
  private final ReasonPolicyService reasons;
  private final AuditWriter audit;

  public WorkflowDefinitions(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader authority,
      ReasonPolicyService reasons,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.authority = authority;
    this.reasons = reasons;
    this.audit = audit;
  }

  @Transactional
  public Created create(UUID actorId, String name) {
    authorize(actorId, null, "workflow.create");
    if (name == null || name.isBlank() || name.length() > 250) throw invalid("INVALID_NAME");
    UUID workflowId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO workflows(id,name,mode,legacy_admission_blocked) VALUES (?,?,'OPEN',false)",
        workflowId,
        name.strip());
    UUID versionId = insertDraft(workflowId, 1);
    recordChange(actorId, workflowId, versionId, "workflow.create", null);
    return new Created(workflowId, versionId);
  }

  @Transactional
  public UUID createDraft(UUID actorId, UUID workflowId, UUID sourceVersionId, String rawReason) {
    var actor = authorize(actorId, workflowId, "workflow.edit_draft");
    lockIdentity(workflowId);
    String reason = reasons.check("workflow.edit_draft", rawReason);
    int next =
        jdbc.queryForObject(
            "SELECT COALESCE(max(version_number),0)+1 FROM workflow_versions WHERE workflow_id=?",
            Integer.class,
            workflowId);
    UUID versionId = insertDraft(workflowId, next);
    if (sourceVersionId != null) {
      authorize(actorId, workflowId, "workflow.read_config");
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              """
          SELECT EXISTS(SELECT 1 FROM workflow_versions
            WHERE id=? AND workflow_id=? AND definition_format='DAG')
          """,
              Boolean.class,
              sourceVersionId,
              workflowId))) throw missing();
      Definition source = readDefinition(sourceVersionId);
      checkSelectorScope(actor, source);
      var unstaffed =
          source.nodes().stream()
              .map(
                  node ->
                      new Node(
                          node.checkpoint(),
                          node.label(),
                          node.requiredRoleId(),
                          node.editingEnabled(),
                          node.referenceMode(),
                          node.acknowledgementMode(),
                          node.recipientSelector(),
                          Set.of()))
              .toList();
      persist(
          versionId,
          new Definition(
              unstaffed,
              source.edges(),
              source.primaryRoutes(),
              source.historyPolicy(),
              source.resubmissionPolicy()),
          actorId);
      jdbc.update(
          "UPDATE workflow_versions SET history_policy=?,resubmission_policy=? WHERE id=?",
          source.historyPolicy().name(),
          source.resubmissionPolicy().name(),
          versionId);
    }
    recordChange(actorId, workflowId, versionId, "workflow.edit_draft", reason);
    return versionId;
  }

  @Transactional
  public long replaceDraft(
      UUID actorId,
      UUID workflowId,
      UUID versionId,
      long expectedVersion,
      Definition definition,
      String rawReason) {
    var actor = authorize(actorId, workflowId, "workflow.edit_draft");
    lockIdentity(workflowId);
    requireDraft(workflowId, versionId, expectedVersion);
    String reason = reasons.check("workflow.edit_draft", rawReason);
    checkShape(definition);
    checkSelectorScope(actor, definition);
    boolean previousStaffing =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM workflow_staffing WHERE version_id=?)",
                Boolean.class,
                versionId));
    if (previousStaffing
        || definition.nodes().stream().anyMatch(node -> !node.occupants().isEmpty())) {
      authorize(actorId, workflowId, "workflow.staffing_manage");
      validateStaffing(definition, false, actor);
    }

    jdbc.update("DELETE FROM workflow_staffing WHERE version_id=?", versionId);
    jdbc.update("DELETE FROM workflow_edges WHERE version_id=?", versionId);
    jdbc.update("DELETE FROM workflow_checkpoint_actions WHERE version_id=?", versionId);
    jdbc.update("DELETE FROM workflow_checkpoints WHERE version_id=?", versionId);
    persist(versionId, definition, actorId);
    jdbc.update(
        """
        UPDATE workflow_versions SET history_policy=?,resubmission_policy=?,version=version+1
        WHERE id=?
        """,
        definition.historyPolicy().name(),
        definition.resubmissionPolicy().name(),
        versionId);
    recordChange(actorId, workflowId, versionId, "workflow.edit_draft", reason);
    return expectedVersion + 1;
  }

  @Transactional
  public VersionDefinition definition(UUID actorId, UUID workflowId, UUID versionId) {
    authorize(actorId, workflowId, "workflow.read_config");
    // Keep the multi-query representation consistent with concurrent draft/staffing saves.
    var rows =
        jdbc.query(
            """
        SELECT v.version,v.lifecycle,w.name,w.version
        FROM workflow_versions v JOIN workflows w ON w.id=v.workflow_id
        WHERE v.id=? AND v.workflow_id=? AND v.definition_format='DAG' FOR SHARE OF v
        """,
            (rs, n) ->
                new VersionRead(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4)),
            versionId,
            workflowId);
    if (rows.isEmpty()) throw missing();
    Map<String, UUID> checkpointIds = new HashMap<>();
    jdbc.query(
        "SELECT client_key,id FROM workflow_checkpoints WHERE version_id=?",
        rs -> {
          checkpointIds.put(rs.getString(1), rs.getObject(2, UUID.class));
        },
        versionId);
    var row = rows.getFirst();
    Definition definition = readDefinition(versionId);
    return new VersionDefinition(
        versionId,
        row.version(),
        row.lifecycle(),
        Map.copyOf(checkpointIds),
        definition,
        row.workflowName(),
        row.workflowVersion(),
        staffingLabels(versionId, definition));
  }

  // Do not turn a configuration read into directory access. Only identities
  // referenced by this authorized version's actual assignments are projected.
  private Map<String, StaffingLabels> staffingLabels(UUID versionId, Definition definition) {
    Map<UUID, String> roles = new HashMap<>();
    jdbc.query(
        """
        SELECT DISTINCT r.id,r.display_name FROM workflow_checkpoints c
        JOIN roles r ON r.id=c.required_role_id WHERE c.version_id=?
        """,
        rs -> {
          roles.put(rs.getObject(1, UUID.class), rs.getString(2));
        },
        versionId);
    Map<UUID, StaffingIdentity> accounts = new HashMap<>();
    jdbc.query(
        """
        SELECT u.id,u.display_name,u.principal_kind,u.role_id,u.unit_id,
          (live.id IS NOT NULL AND NOT u.must_change_password),
          ARRAY(SELECT p.permission_key FROM effective_capabilities p WHERE p.user_id=u.id)
        FROM users u LEFT JOIN live_accounts live ON live.id=u.id
        WHERE EXISTS(SELECT 1 FROM workflow_staffing s
          WHERE s.version_id=? AND s.user_id=u.id AND s.ended_at IS NULL)
        """,
        rs -> {
          UUID id = rs.getObject(1, UUID.class);
          accounts.put(
              id,
              new StaffingIdentity(
                  rs.getString(2),
                  new Actor(
                      id,
                      "ORDINARY".equals(rs.getString(3)),
                      rs.getBoolean(6),
                      rs.getObject(4, UUID.class),
                      rs.getObject(5, UUID.class),
                      Set.of((String[]) rs.getArray(7).getArray()))));
        },
        versionId);
    Set<String> coverageRequired = new WorkflowCoverage(jdbc).requiredCheckpointKeys(versionId);
    Map<String, StaffingLabels> result = new HashMap<>();
    for (Node node : definition.nodes()) {
      var checkpoint = node.checkpoint();
      if (checkpoint.type() != WorkflowGraph.Type.ENTRY
          && checkpoint.type() != WorkflowGraph.Type.HUMAN
          && checkpoint.type() != WorkflowGraph.Type.PASSIVE_DELIVERY) continue;
      var required =
          WorkflowEligibility.requiredCapabilities(
              checkpoint.type(), checkpoint.actions(), node.editingEnabled());
      var occupants =
          node.occupants().stream()
              .map(
                  id -> {
                    var account = accounts.get(id);
                    return new AssignedOccupant(
                        id,
                        account == null ? null : account.displayName(),
                        account != null
                            && node.requiredRoleId() != null
                            && WorkflowEligibility.eligible(
                                node.requiredRoleId(), required, account.actor()));
                  })
              .sorted(java.util.Comparator.comparing(AssignedOccupant::id))
              .toList();
      result.put(
          checkpoint.key(),
          new StaffingLabels(
              node.requiredRoleId(),
              roles.get(node.requiredRoleId()),
              occupants,
              coverageRequired.contains(checkpoint.key())));
    }
    return Map.copyOf(result);
  }

  @Transactional(readOnly = true)
  public Preview preview(UUID actorId, UUID workflowId, Definition definition) {
    var actor = authorize(actorId, workflowId, "workflow.validate");
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM workflows WHERE id=?)", Boolean.class, workflowId))) {
      throw missing();
    }
    return evaluateDefinition(actor, definition);
  }

  private Preview evaluateDefinition(EffectiveAuthority actor, Definition definition) {
    boolean shapeValid = false;
    try {
      checkShape(definition);
      shapeValid = true;
      var workload = validateGraph(actor, definition);
      var diagnostics = staffingDiagnostics(definition, true, actor);
      return new Preview(diagnostics.isEmpty(), workload, diagnostics);
    } catch (DesignProblem problem) {
      var diagnostics = new ArrayList<Diagnostic>();
      if (problem.properties().get("diagnostics") instanceof List<?> items) {
        for (Object item : items)
          if (item instanceof Diagnostic diagnostic) diagnostics.add(diagnostic);
      }
      if (diagnostics.isEmpty()) {
        diagnostics.add(
            new Diagnostic(problem.code(), "ERROR", problem.getMessage(), problem.properties()));
      }
      if (shapeValid) diagnostics.addAll(staffingDiagnostics(definition, true, actor));
      return new Preview(false, null, List.copyOf(diagnostics));
    }
  }

  @Transactional
  public long publish(
      UUID actorId,
      UUID workflowId,
      UUID versionId,
      long expectedIdentityVersion,
      long expectedDraftVersion,
      String rawReason) {
    var actor = authorize(actorId, workflowId, "workflow.publish");
    Identity identity = lockIdentity(workflowId);
    if (identity.version() != expectedIdentityVersion) throw conflict("STALE_WORKFLOW");
    requireDraft(workflowId, versionId, expectedDraftVersion);
    String reason = reasons.check("workflow.publish", rawReason);
    validate(actor, readDefinition(versionId));
    jdbc.update(
        """
        UPDATE workflow_versions SET lifecycle='PUBLISHED',activated_at=clock_timestamp(),version=version+1
        WHERE id=?
        """,
        versionId);
    jdbc.update(
        "UPDATE workflows SET current_version_id=?,version=version+1 WHERE id=?",
        versionId,
        workflowId);
    recordChange(actorId, workflowId, versionId, "workflow.publish", reason);
    return expectedIdentityVersion + 1;
  }

  @Transactional
  public List<StaffingVersion> replaceStaffing(
      UUID actorId, List<StaffingTarget> targets, String rawReason) {
    if (targets == null || targets.isEmpty() || targets.size() > WorkflowGraph.MAX_CHECKPOINTS)
      throw invalid("INVALID_STAFFING_BATCH");

    Set<UUID> checkpoints = new HashSet<>();
    Map<UUID, StaffingTarget> versions = new HashMap<>();
    Set<UUID> workflows = new java.util.TreeSet<>();
    for (StaffingTarget target : targets) {
      if (target == null
          || target.workflowId() == null
          || target.versionId() == null
          || target.checkpointId() == null
          || target.expectedVersion() == null
          || target.expectedVersion() < 0
          || target.userIds() == null
          || target.userIds().size() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS
          || target.userIds().stream().anyMatch(java.util.Objects::isNull)
          || !checkpoints.add(target.checkpointId())) throw invalid("INVALID_STAFFING_TARGET");
      var previous = versions.putIfAbsent(target.versionId(), target);
      if (previous != null
          && (!previous.workflowId().equals(target.workflowId())
              || !previous.expectedVersion().equals(target.expectedVersion())))
        throw invalid("INCONSISTENT_STAFFING_VERSION");
      workflows.add(target.workflowId());
    }
    for (UUID workflowId : workflows) authorize(actorId, workflowId, "workflow.staffing_manage");
    for (UUID workflowId : workflows) lockIdentity(workflowId);

    String reason = reasons.check("workflow.staffing_manage", rawReason);
    var ordered = versions.keySet().stream().sorted().toList();
    for (UUID versionId : ordered) {
      var target = versions.get(versionId);
      var version = lockVersion(target.workflowId(), versionId);
      if (version.version() != target.expectedVersion()) throw conflict("STALE_VERSION");
      if (!Set.of("DRAFT", "PUBLISHED").contains(version.lifecycle()))
        throw conflict("VERSION_IMMUTABLE");
      if ("DRAFT".equals(version.lifecycle()))
        authorize(actorId, target.workflowId(), "workflow.edit_draft");
    }

    String snapshot = audit.actorSnapshot(actorId);
    var coverage = new WorkflowCoverage(jdbc);
    Map<UUID, Actor> accounts = new HashMap<>();
    for (var target : targets) {
      replaceCheckpointStaffing(target, actorId, snapshot, coverage, accounts);
    }
    for (UUID versionId : ordered) {
      jdbc.update("UPDATE workflow_versions SET version=version+1 WHERE id=?", versionId);
      recordChange(
          actorId,
          versions.get(versionId).workflowId(),
          versionId,
          "workflow.staffing_manage",
          reason);
    }
    return ordered.stream()
        .map(id -> new StaffingVersion(id, versions.get(id).expectedVersion() + 1))
        .toList();
  }

  private void replaceCheckpointStaffing(
      StaffingTarget target,
      UUID actorId,
      String snapshot,
      WorkflowCoverage coverage,
      Map<UUID, Actor> accounts) {
    var settings =
        jdbc.query(
            """
            SELECT c.checkpoint_type,c.required_role_id,c.editing_enabled,c.recipient_limit,
              ARRAY(SELECT action_kind FROM workflow_checkpoint_actions a WHERE a.checkpoint_id=c.id)
            FROM workflow_checkpoints c WHERE c.version_id=? AND c.id=?
              AND c.checkpoint_type IN ('ENTRY','HUMAN','PASSIVE_DELIVERY')
            """,
            (rs, n) ->
                new StaffingSettings(
                    WorkflowGraph.Type.valueOf(rs.getString(1)),
                    rs.getObject(2, UUID.class),
                    rs.getBoolean(3),
                    rs.getInt(4),
                    Arrays.stream((String[]) rs.getArray(5).getArray())
                        .map(WorkflowGraph.Action::valueOf)
                        .collect(Collectors.toSet())),
            target.versionId(),
            target.checkpointId());
    if (settings.isEmpty()) throw missing();
    var setting = settings.getFirst();
    boolean passive = setting.type() == WorkflowGraph.Type.PASSIVE_DELIVERY;
    if (passive && target.userIds().size() > setting.recipientLimit())
      throw invalid("RECIPIENT_LIMIT");
    if (!passive && target.userIds().isEmpty() && coverage.requiresCoverage(target.checkpointId()))
      throw conflict("MISSING_COVERAGE");
    var required =
        WorkflowEligibility.requiredCapabilities(
            setting.type(), setting.actions(), setting.editingEnabled());
    for (UUID id : target.userIds()) {
      if (!WorkflowEligibility.eligible(
          setting.roleId(), required, accounts.computeIfAbsent(id, this::staffingActor)))
        throw invalid("INELIGIBLE_OCCUPANT");
    }

    var assigned =
        jdbc.query(
            "SELECT user_id,id FROM workflow_staffing WHERE checkpoint_id=? AND ended_at IS NULL",
            (rs, n) -> new Assignment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)),
            target.checkpointId());
    Set<UUID> retained = new HashSet<>();
    for (var assignment : assigned) {
      if (target.userIds().contains(assignment.userId())) retained.add(assignment.userId());
      else
        jdbc.update(
            "UPDATE workflow_staffing SET ended_at=GREATEST(clock_timestamp(),started_at),ended_by=? WHERE id=?",
            actorId,
            assignment.id());
    }
    for (UUID id : target.userIds()) {
      if (retained.contains(id)) continue;
      jdbc.update(
          """
          INSERT INTO workflow_staffing(id,version_id,checkpoint_id,checkpoint_type,user_id,assigned_by,actor_snapshot)
          VALUES (?,?,?,?,?,?,?::jsonb)
          """,
          UUID.randomUUID(),
          target.versionId(),
          target.checkpointId(),
          setting.type().name(),
          id,
          actorId,
          snapshot);
    }
  }

  public record StaffingUnit(UUID id, String name, long count) {}

  public record StaffingRole(
      UUID id, String displayName, boolean active, long eligibleCount, List<StaffingUnit> units) {}

  public record RecipientIdentity(UUID id, String username, String displayName, String status) {}

  public record StaffingChoice(
      UUID id,
      String username,
      String displayName,
      String unitName,
      boolean eligible,
      String accountStatus,
      Set<String> capabilities,
      boolean fullCapabilitiesVisible,
      List<String> reasons) {}

  private static String capabilityArray(Set<String> keys) {
    // Keys come exclusively from the server capability catalogue, not request text.
    return keys.stream().sorted().collect(Collectors.joining(",", "{", "}"));
  }

  private static void requireProspectiveStaffing(
      UUID role, WorkflowGraph.Type type, Set<WorkflowGraph.Action> actions, boolean editing) {
    if (role == null
        || type == null
        || actions == null
        || !(type == WorkflowGraph.Type.ENTRY && actions.equals(Set.of(WorkflowGraph.Action.SUBMIT))
            || type == WorkflowGraph.Type.HUMAN && !actions.isEmpty()
            || type == WorkflowGraph.Type.PASSIVE_DELIVERY && actions.isEmpty())
        || (editing && type != WorkflowGraph.Type.HUMAN)) throw invalid("INVALID_STAFFING_TARGET");
  }

  private static final String ELIGIBLE_UNITS =
      """
      WITH eligible_units AS (
        SELECT u.role_id, unit.id AS unit_id, unit.name AS unit_name, count(*) AS count
        FROM users u JOIN live_accounts live ON live.id=u.id
        JOIN organizational_units unit ON unit.id=u.unit_id
        WHERE u.principal_kind='ORDINARY' AND NOT u.must_change_password
          AND (SELECT count(*) FROM effective_capabilities c
            WHERE c.user_id=u.id AND c.permission_key=ANY(?::text[]))=?
        GROUP BY u.role_id,unit.id,unit.name
      ), totals AS (
        SELECT role_id,sum(count)::bigint AS total FROM eligible_units GROUP BY role_id
      )
      """;

  @Transactional
  public PageResult<StaffingRole> staffingRoles(
      UUID actorId,
      UUID workflow,
      UUID version,
      WorkflowGraph.Type type,
      Set<WorkflowGraph.Action> actions,
      boolean editing,
      ListQuery query) {
    if (type == null) return staffingRoles(actorId, workflow, version, query);
    var actor = authorize(actorId, workflow, "workflow.edit_draft");
    if (!"DRAFT".equals(lockVersion(workflow, version).lifecycle()))
      throw conflict("VERSION_IMMUTABLE");
    // A draft Human checkpoint can have no actions yet. Role counts in that
    // state are provisional (Read/Edit); occupant selection still needs an action.
    if (!(type == WorkflowGraph.Type.HUMAN && actions != null && actions.isEmpty()))
      requireProspectiveStaffing(new UUID(0, 0), type, actions, editing);
    boolean mayStaff = actor.capabilities().contains("workflow.staffing_manage");
    var required = WorkflowEligibility.requiredCapabilities(type, actions, editing);
    var counts = mayStaff ? required : Set.of("not-a-capability");
    String where =
        " FROM roles r WHERE r.role_key<>'super_user' AND r.display_name ILIKE ? ESCAPE '!'";
    long total =
        jdbc.queryForObject("SELECT count(*)" + where, Long.class, query.literalSubstring());
    var items =
        jdbc.query(
            ELIGIBLE_UNITS
                + """
        SELECT r.id,r.display_name,r.active,COALESCE(t.total,0) AS eligible_count
        FROM roles r LEFT JOIN totals t ON t.role_id=r.id
        WHERE r.role_key<>'super_user' AND r.display_name ILIKE ? ESCAPE '!'
        ORDER BY (COALESCE(t.total,0)>0) DESC,r.active DESC,r.display_name,r.id
        LIMIT ? OFFSET ?
        """,
            (rs, n) ->
                new StaffingRole(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getBoolean(3),
                    rs.getLong(4),
                    List.of()),
            capabilityArray(counts),
            counts.size(),
            query.literalSubstring(),
            query.size(),
            query.offset());
    if (items.isEmpty() || !mayStaff) return PageResult.of(items, query, total);
    var units =
        jdbc.query(
            ELIGIBLE_UNITS
                + "SELECT role_id,unit_id,unit_name,count FROM eligible_units WHERE role_id=ANY(?::uuid[]) ORDER BY unit_name,unit_id",
            (rs, n) ->
                Map.entry(
                    rs.getObject(1, UUID.class),
                    new StaffingUnit(rs.getObject(2, UUID.class), rs.getString(3), rs.getLong(4))),
            capabilityArray(required),
            required.size(),
            items.stream().map(r -> r.id().toString()).collect(Collectors.joining(",", "{", "}")));
    var byRole = new HashMap<UUID, List<StaffingUnit>>();
    for (var unit : units)
      byRole.computeIfAbsent(unit.getKey(), k -> new ArrayList<>()).add(unit.getValue());
    return PageResult.of(
        items.stream()
            .map(
                r ->
                    new StaffingRole(
                        r.id(),
                        r.displayName(),
                        r.active(),
                        r.eligibleCount(),
                        List.copyOf(byRole.getOrDefault(r.id(), List.of()))))
            .toList(),
        query,
        total);
  }

  @Transactional
  public PageResult<StaffingRole> staffingRoles(
      UUID actor, UUID workflow, UUID version, ListQuery query) {
    authorize(actor, workflow, "workflow.edit_draft");
    if (!"DRAFT".equals(lockVersion(workflow, version).lifecycle()))
      throw conflict("VERSION_IMMUTABLE");
    String where =
        " FROM roles r WHERE r.active AND r.role_key <> 'super_user' AND r.display_name ILIKE ? ESCAPE '!'";
    long total =
        jdbc.queryForObject("SELECT count(*)" + where, Long.class, query.literalSubstring());
    var items =
        jdbc.query(
            "SELECT r.id,r.display_name" + where + " ORDER BY r.display_name,r.id LIMIT ? OFFSET ?",
            (rs, n) ->
                new StaffingRole(rs.getObject(1, UUID.class), rs.getString(2), true, 0, List.of()),
            query.literalSubstring(),
            query.size(),
            query.offset());
    return PageResult.of(items, query, total);
  }

  @Transactional
  public PageResult<RecipientIdentity> recipientChoices(
      UUID actorId, UUID workflow, UUID version, Set<UUID> selectedIds, ListQuery query) {
    var actor = authorize(actorId, workflow, "workflow.edit_draft");
    if (!"DRAFT".equals(lockVersion(workflow, version).lifecycle()))
      throw conflict("VERSION_IMMUTABLE");
    var scope = actor.scope();
    String unitClause =
        switch (scope.unitMode()) {
          case ALL_UNITS -> "";
          case OWN_UNIT -> " AND u.unit_id=?";
          case OWN_AND_SELECTED -> " AND u.unit_id=ANY(?::uuid[])";
        };
    boolean resolvingSelection = selectedIds != null && !selectedIds.isEmpty();
    if (resolvingSelection && selectedIds.size() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS)
      throw invalid("INVALID_SELECTOR", Map.of());
    String where =
        " FROM users u WHERE u.principal_kind='ORDINARY'"
            + unitClause
            + (resolvingSelection
                ? " AND u.id=ANY(?::uuid[])"
                : " AND (u.username ILIKE ? ESCAPE '!' OR u.display_name ILIKE ? ESCAPE '!')");
    var args = new ArrayList<Object>();
    if (scope.unitMode() == com.oas.server.security.AdministrativeScope.UnitMode.OWN_UNIT)
      args.add(actor.unitId());
    if (scope.unitMode() == com.oas.server.security.AdministrativeScope.UnitMode.OWN_AND_SELECTED)
      args.add(
          java.util.stream.Stream.concat(
                  java.util.stream.Stream.of(actor.unitId()), scope.units().stream())
              .map(UUID::toString)
              .collect(Collectors.joining(",", "{", "}")));
    if (resolvingSelection) {
      args.add(selectedIds.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")));
    } else {
      args.add(query.literalSubstring());
      args.add(query.literalSubstring());
    }
    long total = jdbc.queryForObject("SELECT count(*)" + where, Long.class, args.toArray());
    var pageArgs = new ArrayList<>(args);
    pageArgs.add(query.size());
    pageArgs.add(query.offset());
    var items =
        jdbc.query(
            "SELECT u.id,u.username,u.display_name,u.account_status"
                + where
                + " ORDER BY u.display_name,u.id LIMIT ? OFFSET ?",
            (rs, n) ->
                new RecipientIdentity(
                    rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)),
            pageArgs.toArray());
    return PageResult.of(items, query, total);
  }

  @Transactional
  public PageResult<StaffingChoice> staffingChoices(
      UUID actor,
      UUID workflow,
      UUID version,
      UUID checkpointId,
      UUID roleId,
      WorkflowGraph.Type type,
      Set<WorkflowGraph.Action> actions,
      boolean editing,
      ListQuery query) {
    return staffingChoices(
        actor,
        workflow,
        version,
        checkpointId,
        roleId,
        type,
        actions,
        editing,
        false,
        null,
        "all",
        "name",
        query);
  }

  @Transactional
  public PageResult<StaffingChoice> staffingChoices(
      UUID actor,
      UUID workflow,
      UUID version,
      UUID checkpointId,
      UUID roleId,
      WorkflowGraph.Type type,
      Set<WorkflowGraph.Action> actions,
      boolean editing,
      boolean includeIneligible,
      UUID unitId,
      String eligibility,
      String sort,
      ListQuery query) {
    return staffingChoices(
        actor,
        workflow,
        version,
        checkpointId,
        roleId,
        type,
        actions,
        editing,
        includeIneligible,
        unitId,
        null,
        null,
        eligibility,
        sort,
        query);
  }

  @Transactional
  public PageResult<StaffingChoice> staffingChoices(
      UUID actor,
      UUID workflow,
      UUID version,
      UUID checkpointId,
      UUID roleId,
      WorkflowGraph.Type type,
      Set<WorkflowGraph.Action> actions,
      boolean editing,
      boolean includeIneligible,
      UUID unitId,
      String unitSearch,
      Set<UUID> selectedIds,
      String eligibility,
      String sort,
      ListQuery query) {
    var viewer = authorize(actor, workflow, "workflow.staffing_manage");
    if (selectedIds != null
        && (selectedIds.size() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS
            || selectedIds.stream().anyMatch(java.util.Objects::isNull)))
      throw invalid("INVALID_STAFFING_FILTER");
    if (unitSearch != null && unitSearch.length() > 250) throw invalid("INVALID_STAFFING_FILTER");
    var current = lockVersion(workflow, version);
    if ("PUBLISHED".equals(current.lifecycle())) {
      if (checkpointId == null) throw invalid("INVALID_STAFFING_TARGET");
      var settings =
          jdbc.query(
              """
          SELECT c.checkpoint_type,c.required_role_id,c.editing_enabled,
            ARRAY(SELECT action_kind FROM workflow_checkpoint_actions a WHERE a.checkpoint_id=c.id)
          FROM workflow_checkpoints c WHERE c.version_id=? AND c.id=?
            AND c.checkpoint_type IN ('ENTRY','HUMAN','PASSIVE_DELIVERY')
          """,
              (rs, n) ->
                  new StaffingSettings(
                      WorkflowGraph.Type.valueOf(rs.getString(1)),
                      rs.getObject(2, UUID.class),
                      rs.getBoolean(3),
                      0,
                      Arrays.stream((String[]) rs.getArray(4).getArray())
                          .map(WorkflowGraph.Action::valueOf)
                          .collect(Collectors.toSet())),
              version,
              checkpointId);
      if (settings.isEmpty()) throw missing();
      var setting = settings.getFirst();
      roleId = setting.roleId();
      type = setting.type();
      actions = setting.actions();
      editing = setting.editingEnabled();
    } else if ("DRAFT".equals(current.lifecycle())) {
      authorize(actor, workflow, "workflow.edit_draft");
      requireProspectiveStaffing(roleId, type, actions, editing);
    } else throw conflict("VERSION_UNAVAILABLE");
    var required = WorkflowEligibility.requiredCapabilities(type, actions, editing);
    // Staffing access is independent of directory management access. Eligible accounts
    // are a minimal workflow projection; ineligible accounts require existing user.read authority.
    boolean directory =
        includeIneligible
            && viewer.capabilities().contains("user.read")
            && viewer.targets().contains(new EffectiveAuthority.Target("user.read", roleId));
    String unitScope =
        switch (viewer.scope().unitMode()) {
          case ALL_UNITS -> "true";
          case OWN_UNIT -> "u.unit_id=CAST(? AS uuid)";
          case OWN_AND_SELECTED -> "(u.unit_id=CAST(? AS uuid) OR u.unit_id=ANY(?::uuid[]))";
        };
    List<Object> args = new ArrayList<>();
    String visibleDetails = directory ? unitScope : "false";
    if (directory
        && viewer.scope().unitMode()
            != com.oas.server.security.AdministrativeScope.UnitMode.ALL_UNITS) {
      args.add(viewer.unitId());
      if (viewer.scope().unitMode()
          == com.oas.server.security.AdministrativeScope.UnitMode.OWN_AND_SELECTED)
        args.add(
            viewer.scope().units().stream()
                .map(UUID::toString)
                .collect(Collectors.joining(",", "{", "}")));
    }
    args.add(capabilityArray(required));
    args.add(required.size());
    args.add(roleId);
    args.add(query.literalSubstring());
    args.add(query.literalSubstring());
    args.add(query.literalSubstring());
    String cte =
        """
        WITH candidates AS (
          SELECT u.id,u.username,u.display_name,unit.id AS unit_id,unit.name AS unit_name,
            u.account_status,r.active AS role_active,unit.active AS unit_active,u.must_change_password,
            ARRAY(SELECT c.permission_key FROM effective_capabilities c
              WHERE c.user_id=u.id AND c.permission_key LIKE 'letter.%%') AS capabilities,
            ( %s ) AS details_visible,
            (live.id IS NOT NULL AND NOT u.must_change_password AND
              (SELECT count(*) FROM effective_capabilities c WHERE c.user_id=u.id
                 AND c.permission_key=ANY(?::text[]))=?) AS eligible
          FROM users u JOIN roles r ON r.id=u.role_id
          JOIN organizational_units unit ON unit.id=u.unit_id
          LEFT JOIN live_accounts live ON live.id=u.id
          WHERE u.principal_kind='ORDINARY' AND u.role_id=?
            AND (u.display_name ILIKE ? ESCAPE '!' OR u.username ILIKE ? ESCAPE '!' OR unit.name ILIKE ? ESCAPE '!')
        )
        """
            .formatted(visibleDetails);
    String where = " FROM candidates WHERE (eligible OR details_visible)";
    if (unitId != null) {
      where += " AND unit_id=?";
      args.add(unitId);
    }
    if (unitSearch != null && !unitSearch.isBlank()) {
      where += " AND unit_name ILIKE ? ESCAPE '!'";
      args.add(new ListQuery(0, 1, unitSearch, ListQuery.Direction.ASC).literalSubstring());
    }
    if (selectedIds != null) {
      where += " AND id=ANY(?::uuid[])";
      args.add(selectedIds.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")));
    }
    where +=
        switch (eligibility) {
          case "all" -> "";
          case "eligible" -> " AND eligible";
          case "ineligible" -> " AND NOT eligible";
          default -> throw invalid("INVALID_STAFFING_FILTER");
        };
    String order =
        query.orderBy(
            sort,
            Map.of("name", "display_name", "unit", "unit_name", "username", "username"),
            "id");
    long total = jdbc.queryForObject(cte + "SELECT count(*)" + where, Long.class, args.toArray());
    args.add(query.size());
    args.add(query.offset());
    var items =
        jdbc.query(
            cte + "SELECT *" + where + " ORDER BY eligible DESC," + order + " LIMIT ? OFFSET ?",
            (rs, n) -> {
              boolean eligible = rs.getBoolean("eligible"),
                  details = rs.getBoolean("details_visible");
              Set<String> capabilities = Set.of((String[]) rs.getArray("capabilities").getArray());
              var why = new ArrayList<String>();
              if (details && !eligible) {
                if (!"ACTIVE".equals(rs.getString("account_status")))
                  why.add(
                      "Account "
                          + rs.getString("account_status").toLowerCase(java.util.Locale.ROOT));
                if (!rs.getBoolean("role_active")) why.add("Role inactive");
                if (!rs.getBoolean("unit_active")) why.add("Organizational unit inactive");
                if (rs.getBoolean("must_change_password")) why.add("Password change required");
                var missing = new java.util.TreeSet<>(required);
                missing.removeAll(capabilities);
                if (!missing.isEmpty())
                  why.add("Missing permissions: " + String.join(", ", missing));
                if (why.isEmpty()) why.add("Account unavailable");
              }
              return new StaffingChoice(
                  rs.getObject("id", UUID.class),
                  rs.getString("username"),
                  rs.getString("display_name"),
                  rs.getString("unit_name"),
                  eligible,
                  details ? rs.getString("account_status") : null,
                  details ? capabilities : required,
                  details,
                  List.copyOf(why));
            },
            args.toArray());
    return PageResult.of(items, query, total);
  }

  private record StaffingSettings(
      WorkflowGraph.Type type,
      UUID roleId,
      boolean editingEnabled,
      int recipientLimit,
      Set<WorkflowGraph.Action> actions) {}

  public record TerminationImpact(long version, long activeInstances, long pendingDispatches) {}

  @Transactional
  public long suspend(
      UUID actorId,
      UUID workflow,
      UUID version,
      long expected,
      boolean suspended,
      String rawReason) {
    authorize(actorId, workflow, "workflow.suspend_resume");
    Identity identity = lockIdentity(workflow);
    String reason = reasons.check("workflow.suspend_resume", rawReason);
    if (version == null) {
      if (identity.version() != expected) throw conflict("STALE_WORKFLOW");
      if (!suspended) for (UUID relevant : operationalVersions(workflow)) requireCoverage(relevant);
      jdbc.update(
          "UPDATE workflows SET suspended_at=CASE WHEN ? THEN COALESCE(suspended_at,clock_timestamp()) END,version=version+1 WHERE id=?",
          suspended,
          workflow);
    } else {
      requirePublished(workflow, version, expected);
      if (!suspended && operationalVersions(workflow).contains(version)) requireCoverage(version);
      jdbc.update(
          "UPDATE workflow_versions SET suspended_at=CASE WHEN ? THEN COALESCE(suspended_at,clock_timestamp()) END,version=version+1 WHERE id=?",
          suspended,
          version);
    }
    recordChange(
        actorId, workflow, version, suspended ? "workflow.suspend" : "workflow.resume", reason);
    return expected + 1;
  }

  @Transactional
  public long admission(
      UUID actorId, UUID workflow, long expected, boolean enabled, String rawReason) {
    authorize(actorId, workflow, "workflow.admission_manage");
    Identity identity = lockIdentity(workflow);
    if (identity.version() != expected) throw conflict("STALE_WORKFLOW");
    String reason = reasons.check("workflow.admission_manage", rawReason);
    if (enabled) {
      UUID current =
          jdbc.queryForObject(
              "SELECT current_version_id FROM workflows WHERE id=?", UUID.class, workflow);
      if (current == null) throw conflict("WORKFLOW_UNAVAILABLE");
      Draft version = lockVersion(workflow, current);
      if (!"PUBLISHED".equals(version.lifecycle())
          || !Boolean.TRUE.equals(
              jdbc.queryForObject(
                  """
          SELECT w.suspended_at IS NULL AND v.suspended_at IS NULL
          FROM workflows w JOIN workflow_versions v ON v.id=w.current_version_id WHERE w.id=?
          """,
                  Boolean.class,
                  workflow))) throw conflict("WORKFLOW_UNAVAILABLE");
      validateStaffing(readDefinition(current), true);
    }
    jdbc.update(
        "UPDATE workflows SET mode=?,version=version+1 WHERE id=?",
        enabled ? "OPEN" : "DRAINING",
        workflow);
    recordChange(
        actorId,
        workflow,
        null,
        enabled ? "workflow.admission_open" : "workflow.admission_closed",
        reason);
    return expected + 1;
  }

  @Transactional
  public long sourceAdmission(
      UUID actorId, UUID workflow, UUID version, long expected, boolean enabled, String rawReason) {
    authorize(actorId, workflow, "workflow.admission_manage");
    lockIdentity(workflow);
    requirePublished(workflow, version, expected);
    String reason = reasons.check("workflow.admission_manage", rawReason);
    if (enabled) {
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              """
          SELECT w.suspended_at IS NULL AND v.suspended_at IS NULL AND w.mode='OPEN'
            AND v.resubmission_policy='SOURCE' FROM workflow_versions v
          JOIN workflows w ON w.id=v.workflow_id WHERE v.id=?
          """,
              Boolean.class,
              version))) throw conflict("RESUBMISSION_UNAVAILABLE");
      validateStaffing(readDefinition(version), true);
    }
    jdbc.update(
        "UPDATE workflow_versions SET source_admission=?,version=version+1 WHERE id=?",
        enabled,
        version);
    recordChange(
        actorId,
        workflow,
        version,
        enabled ? "workflow.source_admission_open" : "workflow.source_admission_closed",
        reason);
    return expected + 1;
  }

  @Transactional
  public long retire(UUID actorId, UUID workflow, UUID version, long expected, String rawReason) {
    authorize(actorId, workflow, "workflow.retire");
    lockIdentity(workflow);
    requirePublished(workflow, version, expected);
    String reason = reasons.check("workflow.retire", rawReason);
    var impact = impact(workflow, version, expected);
    boolean sourceOpen =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT source_admission FROM workflow_versions WHERE id=?",
                Boolean.class,
                version));
    if (impact.activeInstances() != 0 || impact.pendingDispatches() != 0 || sourceOpen)
      throw conflict("WORKFLOW_UNFINISHED");
    jdbc.update(
        "UPDATE workflows SET current_version_id=NULL,version=version+1 WHERE id=? AND current_version_id=?",
        workflow,
        version);
    jdbc.update(
        "UPDATE workflow_versions SET lifecycle='RETIRED',ended_at=GREATEST(clock_timestamp(),activated_at),version=version+1 WHERE id=?",
        version);
    recordChange(actorId, workflow, version, "workflow.retire", reason);
    return expected + 1;
  }

  @Transactional
  public TerminationImpact terminationImpact(UUID actorId, UUID workflow, UUID version) {
    requireSystem(actorId);
    Identity identity = lockIdentity(workflow);
    return impact(
        workflow,
        version,
        version == null ? identity.version() : lockVersion(workflow, version).version());
  }

  @Transactional
  public TerminationImpact terminate(
      UUID actorId, UUID workflow, UUID version, long expected, boolean confirm, String rawReason) {
    requireSystem(actorId);
    if (!confirm) throw invalid("CONFIRMATION_REQUIRED");
    Identity identity = lockIdentity(workflow);
    if (version == null && identity.version() != expected) throw conflict("STALE_WORKFLOW");
    if (version != null) requirePublished(workflow, version, expected);
    String reason = reasons.check("system.workflow.terminate", rawReason);
    var result = impact(workflow, version, expected);
    UUID change = recordChange(actorId, workflow, version, "system.workflow.terminate", reason);
    jdbc.update(
        """
        UPDATE workflow_tasks t SET state='TERMINATED',resolved_at=GREATEST(clock_timestamp(),t.created_at),version=t.version+1
        FROM workflow_instances i WHERE i.id=t.instance_id AND i.workflow_id=?
          AND (?::uuid IS NULL OR i.version_id=?) AND t.state='PENDING'
        """,
        workflow,
        version,
        version);
    jdbc.update(
        """
        UPDATE workflow_dispatches d SET state='CANCELED',resolved_at=GREATEST(clock_timestamp(),d.created_at),diagnostic='WORKFLOW_TERMINATED'
        FROM workflow_versions v WHERE v.id=d.version_id AND v.workflow_id=?
          AND (?::uuid IS NULL OR v.id=?) AND d.state='PENDING'
        """,
        workflow,
        version,
        version);
    jdbc.update(
        """
        UPDATE workflow_instances SET state='TERMINATED',ended_at=GREATEST(clock_timestamp(),started_at),termination_change_id=?
        WHERE workflow_id=? AND (?::uuid IS NULL OR version_id=?) AND state IN ('ACTIVE','FINISHING')
        """,
        change,
        workflow,
        version,
        version);
    jdbc.update(
        """
        UPDATE execution_groups SET terminated_at=GREATEST(clock_timestamp(),started_at)
        WHERE workflow_id=? AND (?::uuid IS NULL OR version_id=?)
          AND completed_at IS NULL AND terminated_at IS NULL
        """,
        workflow,
        version,
        version);
    jdbc.update(
        """
        UPDATE workflow_versions SET lifecycle='TERMINATED',ended_at=GREATEST(clock_timestamp(),activated_at),
          source_admission=false,version=version+1
        WHERE workflow_id=? AND (?::uuid IS NULL OR id=?) AND lifecycle IN ('DRAFT','PUBLISHED')
        """,
        workflow,
        version,
        version);
    if (version == null) {
      jdbc.update(
          """
          UPDATE workflows SET current_version_id=NULL,mode='CLOSED',terminated_at=clock_timestamp(),
            version=version+1 WHERE id=?
          """,
          workflow);
    } else {
      jdbc.update(
          "UPDATE workflows SET current_version_id=NULL,version=version+1 WHERE id=? AND current_version_id=?",
          workflow,
          version);
    }
    return new TerminationImpact(
        expected + 1, result.activeInstances(), result.pendingDispatches());
  }

  public record VersionSummary(
      UUID id,
      int number,
      long version,
      String lifecycle,
      boolean suspended,
      boolean sourceAdmission) {}

  @Transactional(readOnly = true)
  public List<VersionSummary> versions(UUID actor, UUID workflow, int page, int size) {
    authorize(actor, workflow, "workflow.read_config");
    if (page < 0 || size < 1 || size > 100) throw invalid("INVALID_PAGE");
    return jdbc.query(
        """
        SELECT id,version_number,version,lifecycle,suspended_at IS NOT NULL,source_admission
        FROM workflow_versions WHERE workflow_id=? AND definition_format='DAG'
        ORDER BY version_number DESC LIMIT ? OFFSET ?
        """,
        (rs, n) ->
            new VersionSummary(
                rs.getObject(1, UUID.class),
                rs.getInt(2),
                rs.getLong(3),
                rs.getString(4),
                rs.getBoolean(5),
                rs.getBoolean(6)),
        workflow,
        size,
        (long) page * size);
  }

  @Transactional
  public TerminationImpact operations(UUID actor, UUID workflow, UUID version) {
    authorize(actor, workflow, "workflow.execution_inspect");
    lockIdentity(workflow);
    return impact(workflow, version, lockVersion(workflow, version).version());
  }

  private void requireCoverage(UUID version) {
    if (!new WorkflowCoverage(jdbc).uncoveredForVersion(version).isEmpty())
      throw conflict("MISSING_COVERAGE");
  }

  private List<UUID> operationalVersions(UUID workflow) {
    return jdbc.queryForList(
        """
        SELECT v.id FROM workflow_versions v JOIN workflows w ON w.id=v.workflow_id
        WHERE v.workflow_id=? AND v.lifecycle='PUBLISHED' AND
          (w.current_version_id=v.id OR v.source_admission OR EXISTS(
            SELECT 1 FROM workflow_instances i WHERE i.version_id=v.id AND i.state='ACTIVE'))
        ORDER BY v.id
        """,
        UUID.class,
        workflow);
  }

  private void requirePublished(UUID workflow, UUID version, long expected) {
    Draft row = lockVersion(workflow, version);
    if (row.version() != expected) throw conflict("STALE_VERSION");
    if (!"PUBLISHED".equals(row.lifecycle())) throw conflict("VERSION_UNAVAILABLE");
  }

  private TerminationImpact impact(UUID workflow, UUID version, long rowVersion) {
    return jdbc.queryForObject(
        """
        SELECT (SELECT count(*) FROM workflow_instances i WHERE i.workflow_id=?
                   AND (?::uuid IS NULL OR i.version_id=?) AND i.state IN ('ACTIVE','FINISHING')),
               (SELECT count(*) FROM workflow_dispatches d JOIN workflow_versions v ON v.id=d.version_id
                 WHERE v.workflow_id=? AND (?::uuid IS NULL OR v.id=?) AND d.state='PENDING')
        """,
        (rs, n) -> new TerminationImpact(rowVersion, rs.getLong(1), rs.getLong(2)),
        workflow,
        version,
        version,
        workflow,
        version,
        version);
  }

  private void requireSystem(UUID actorId) {
    guard.acquire(false);
    var actor = authority.read(actorId);
    if (!actor.system() || !actor.available() || actor.mustChangePassword())
      throw new ContractProblem(CommonErrors.FORBIDDEN);
  }

  private void validate(EffectiveAuthority actor, Definition definition) {
    var result = evaluateDefinition(actor, definition);
    if (result.valid()) return;
    var first = result.diagnostics().getFirst();
    var properties = new HashMap<String, Object>(first.references());
    properties.put("diagnostics", result.diagnostics());
    throw new ContractProblem(
        new ErrorDefinition(
            first.code(),
            HttpStatus.BAD_REQUEST,
            ErrorDefinition.FailureKind.EXPECTED,
            first.explanation()),
        properties,
        null);
  }

  private WorkflowGraph.Workload validateGraph(EffectiveAuthority actor, Definition definition) {
    checkSelectorScope(actor, definition);
    Map<WorkflowGraph.RouteKey, String> routes = new HashMap<>();
    definition.primaryRoutes().forEach(primary -> routes.put(primary.route(), primary.edgeKey()));
    WorkflowGraph graph;
    try {
      graph =
          new WorkflowGraph(
              definition.nodes().stream().map(Node::checkpoint).toList(),
              definition.edges(),
              routes);
    } catch (WorkflowGraph.GraphProblem ex) {
      if (!ex.problems().isEmpty()) {
        List<Diagnostic> diagnostics = new ArrayList<>();
        for (var problem : ex.problems())
          addShapeIssue(diagnostics, problem.getMessage(), problem.references());
        throw shapeProblem(diagnostics);
      }
      throw invalid(ex.getMessage(), ex.references());
    }
    return graph.workload();
  }

  private void validateStaffing(Definition definition, boolean requireCoverage) {
    validateStaffing(definition, requireCoverage, null);
  }

  private void validateStaffing(
      Definition definition, boolean requireCoverage, EffectiveAuthority viewer) {
    var diagnostics = staffingDiagnostics(definition, requireCoverage, viewer);
    if (!diagnostics.isEmpty()) {
      var problem = diagnostics.getFirst();
      throw new ContractProblem(
          new ErrorDefinition(
              problem.code(),
              HttpStatus.BAD_REQUEST,
              ErrorDefinition.FailureKind.EXPECTED,
              problem.explanation()),
          problem.references(),
          null);
    }
  }

  private List<Diagnostic> staffingDiagnostics(
      Definition definition, boolean requireCoverage, EffectiveAuthority viewer) {
    Map<UUID, EffectiveAuthority> accounts = new HashMap<>();
    List<Diagnostic> diagnostics = new java.util.ArrayList<>();
    for (Node node : definition.nodes()) {
      var checkpoint = node.checkpoint();
      boolean human =
          checkpoint.type() == WorkflowGraph.Type.ENTRY
              || checkpoint.type() == WorkflowGraph.Type.HUMAN;
      var required =
          WorkflowEligibility.requiredCapabilities(
              checkpoint.type(), checkpoint.actions(), node.editingEnabled());
      boolean staffed = human || checkpoint.type() == WorkflowGraph.Type.PASSIVE_DELIVERY;
      if (requireCoverage && staffed && node.requiredRoleId() == null) {
        diagnostics.add(
            new Diagnostic(
                "MISSING_REQUIRED_ROLE",
                "ERROR",
                "Choose a required role for this checkpoint.",
                Map.of("checkpoint", checkpoint.key())));
        continue;
      } else if (requireCoverage
          && staffed
          && !Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS(SELECT 1 FROM roles WHERE id=? AND active AND role_key<>'super_user')",
                  Boolean.class,
                  node.requiredRoleId()))) {
        diagnostics.add(
            new Diagnostic(
                "INACTIVE_REQUIRED_ROLE",
                "ERROR",
                "Choose an active ordinary role for this checkpoint.",
                Map.of("checkpoint", checkpoint.key())));
      }
      if (requireCoverage && human && node.occupants().isEmpty()) {
        diagnostics.add(
            new Diagnostic(
                "MISSING_COVERAGE",
                "ERROR",
                "Assign at least one eligible occupant to this checkpoint.",
                Map.of("checkpoint", checkpoint.key())));
      }
      for (UUID occupant : node.occupants().stream().sorted().toList()) {
        String reason = "The selected account is unavailable for this assignment.";
        try {
          var account = accounts.computeIfAbsent(occupant, authority::read);
          var actor =
              new Actor(
                  occupant,
                  !account.system(),
                  account.available() && !account.mustChangePassword(),
                  account.roleId(),
                  account.unitId(),
                  account.capabilities());
          if (WorkflowEligibility.eligible(node.requiredRoleId(), required, actor)) continue;
          // Only disclose live account details to a viewer with the corresponding unit scope.
          if (viewer != null
              && !account.system()
              && (viewer.system()
                  || (viewer.capabilities().contains("user.read")
                      && viewer
                          .targets()
                          .contains(new EffectiveAuthority.Target("user.read", account.roleId()))
                      && viewer.scope().includesUnit(viewer.unitId(), account.unitId())))) {
            var missing = new java.util.TreeSet<>(required);
            missing.removeAll(account.capabilities());
            List<String> reasons = new java.util.ArrayList<>();
            if (!"ACTIVE".equals(account.status()))
              reasons.add(
                  "account status is " + account.status().toLowerCase(java.util.Locale.ROOT));
            if (!account.roleActive()) reasons.add("the assigned role is inactive");
            if (!account.unitActive()) reasons.add("the organizational unit is inactive");
            if (account.mustChangePassword()) reasons.add("a password change is required");
            if (!java.util.Objects.equals(node.requiredRoleId(), account.roleId()))
              reasons.add("the required role does not match");
            if (!missing.isEmpty())
              reasons.add("missing permissions: " + String.join(", ", missing));
            if (reasons.isEmpty()) reasons.add("the account is not currently eligible");
            reason = "The selected account cannot be assigned: " + String.join("; ", reasons) + ".";
          }
        } catch (EmptyResultDataAccessException ex) {
          // Do not disclose whether an arbitrary, unscoped account ID exists.
        }
        diagnostics.add(
            new Diagnostic(
                "INELIGIBLE_OCCUPANT",
                "ERROR",
                reason,
                Map.of("checkpoint", checkpoint.key(), "occupantId", occupant.toString())));
      }
    }
    return List.copyOf(diagnostics);
  }

  private Actor staffingActor(UUID id) {
    try {
      var account = authority.read(id);
      return new Actor(
          id,
          !account.system(),
          account.available() && !account.mustChangePassword(),
          account.roleId(),
          account.unitId(),
          account.capabilities());
    } catch (EmptyResultDataAccessException ex) {
      throw invalid("INELIGIBLE_OCCUPANT");
    }
  }

  private void checkShape(Definition definition) {
    if (definition == null
        || definition.nodes() == null
        || definition.edges() == null
        || definition.primaryRoutes() == null
        || definition.historyPolicy() == null
        || definition.resubmissionPolicy() == null) throw invalid("INVALID_DEFINITION");
    if (definition.nodes().size() > WorkflowGraph.MAX_CHECKPOINTS
        || definition.edges().size() > WorkflowGraph.MAX_EDGES
        || definition.primaryRoutes().size()
            > WorkflowGraph.MAX_CHECKPOINTS * WorkflowGraph.Action.values().length)
      throw invalid("DEFINITION_LIMIT");

    Map<String, Node> nodes = new HashMap<>();
    Map<String, Integer> nodeIndexes = new HashMap<>();
    List<Diagnostic> issues = new ArrayList<>();
    for (int index = 0; index < definition.nodes().size(); index++) {
      Node node = definition.nodes().get(index);
      if (node == null
          || node.checkpoint() == null
          || node.checkpoint().type() == null
          || node.checkpoint().key() == null
          || node.checkpoint().key().isBlank()
          || node.label() == null
          || node.label().isBlank()
          || node.label().length() > 250
          || node.occupants() == null
          || node.occupants().stream().anyMatch(java.util.Objects::isNull)) {
        addShapeIssue(issues, "INVALID_CHECKPOINT", Map.of("field", "nodes[" + index + "]"));
        continue;
      }
      String checkpointKey = node.checkpoint().key();
      if (checkpointKey.length() > 100) {
        addShapeIssue(
            issues,
            "INVALID_CHECKPOINT_KEY",
            Map.of("field", "nodes[" + index + "].checkpoint.key"));
        continue;
      }
      Integer firstIndex = nodeIndexes.putIfAbsent(checkpointKey, index);
      if (firstIndex != null) {
        addShapeIssue(
            issues,
            "DUPLICATE_CHECKPOINT",
            Map.of(
                "checkpoint",
                checkpointKey,
                "fields",
                List.of(
                    "nodes[" + firstIndex + "].checkpoint.key",
                    "nodes[" + index + "].checkpoint.key")));
        continue;
      }
      nodes.put(checkpointKey, node);
      var checkpoint = node.checkpoint();
      boolean passive = checkpoint.type() == WorkflowGraph.Type.PASSIVE_DELIVERY;
      boolean notification = checkpoint.type() == WorkflowGraph.Type.WORKFLOW_NOTIFICATION;
      boolean manned =
          passive
              || checkpoint.type() == WorkflowGraph.Type.ENTRY
              || checkpoint.type() == WorkflowGraph.Type.HUMAN;
      if ((!manned && node.requiredRoleId() != null)
          || (manned && node.requiredRoleId() == null && !node.occupants().isEmpty()))
        addCheckpointFieldIssue(issues, checkpoint.key(), index, "requiredRoleId");
      if (node.editingEnabled() && checkpoint.type() != WorkflowGraph.Type.HUMAN)
        addCheckpointFieldIssue(issues, checkpoint.key(), index, "editingEnabled");
      if ((!passive && !notification && node.referenceMode() != null)
          || (node.acknowledgementMode() != null) != (passive || notification))
        addCheckpointFieldIssue(
            issues,
            checkpoint.key(),
            index,
            node.referenceMode() != null ? "referenceMode" : "acknowledgementMode");
      if ((node.recipientSelector() != null) != notification)
        addCheckpointFieldIssue(issues, checkpoint.key(), index, "recipientSelector");
      if ((!manned && !node.occupants().isEmpty())
          || node.occupants().size() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS
          || (passive && node.occupants().size() > checkpoint.recipientLimit()))
        addCheckpointFieldIssue(issues, checkpoint.key(), index, "occupants");
      if ((notification && checkpoint.recipientLimit() != WorkflowGraph.MAX_SELECTOR_ACCOUNTS)
          || (!notification && !passive && checkpoint.recipientLimit() != 0)
          || (passive
              && (checkpoint.recipientLimit() < 0
                  || checkpoint.recipientLimit() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS)))
        addCheckpointFieldIssue(issues, checkpoint.key(), index, "recipientLimit");
      if (notification
          && node.recipientSelector() != null
          && (node.recipientSelector().length() > 16_000
              || !validSelector(node.recipientSelector())))
        addShapeIssue(
            issues,
            "INVALID_SELECTOR",
            Map.of(
                "checkpoint", checkpoint.key(), "field", "nodes[" + index + "].recipientSelector"));
      if (checkpoint.type() != WorkflowGraph.Type.HUMAN
          && checkpoint.actions().stream()
              .anyMatch(
                  action ->
                      checkpoint.type() != WorkflowGraph.Type.ENTRY
                          || action != WorkflowGraph.Action.SUBMIT))
        addShapeIssue(
            issues,
            "INVALID_CHECKPOINT_ACTION",
            Map.of("checkpoint", checkpoint.key(), "field", "nodes[" + index + "].actions"));
    }
    if (!issues.isEmpty()) throw shapeProblem(issues);

    Map<String, WorkflowGraph.Edge> edges = new HashMap<>();
    Set<List<String>> endpoints = new HashSet<>();
    for (int index = 0; index < definition.edges().size(); index++) {
      var edge = definition.edges().get(index);
      String invalidEdge = null;
      if (edge == null) invalidEdge = "INVALID_EDGE";
      else if (edge.key() == null || edge.key().isBlank() || edge.key().length() > 100)
        invalidEdge = "INVALID_EDGE_KEY";
      else if (!nodes.containsKey(edge.source()) || !nodes.containsKey(edge.destination()))
        invalidEdge = "UNKNOWN_EDGE_ENDPOINT";
      else if (edge.source().equals(edge.destination())) invalidEdge = "SELF_EDGE";
      else if (edge.signals() == null || edge.signals().isEmpty())
        invalidEdge = "MISSING_EDGE_SIGNAL";
      else if (nodes.get(edge.destination()).checkpoint().type() == WorkflowGraph.Type.ENTRY)
        invalidEdge = "INCOMING_ENTRY_EDGE";
      else if (edges.containsKey(edge.key())) invalidEdge = "DUPLICATE_EDGE_KEY";
      else if (!endpoints.add(List.of(edge.source(), edge.destination())))
        invalidEdge = "DUPLICATE_DESTINATION";
      if (invalidEdge != null) {
        addShapeIssue(issues, invalidEdge, edgeReferences(edge, index, nodes));
        continue;
      }
      edges.put(edge.key(), edge);
      for (var signal : edge.signals()) {
        if (nodes.get(edge.source()).checkpoint().actions().stream()
            .noneMatch(action -> action.signal == signal))
          addShapeIssue(
              issues,
              "UNSUPPORTED_SIGNAL",
              Map.of("edge", edge.key(), "checkpoint", edge.source(), "signal", signal.name()));
      }
    }
    if (!issues.isEmpty()) throw shapeProblem(issues);
    Set<WorkflowGraph.RouteKey> routes = new HashSet<>();
    for (int index = 0; index < definition.primaryRoutes().size(); index++) {
      var primary = definition.primaryRoutes().get(index);
      var edge = primary == null ? null : edges.get(primary.edgeKey());
      if (primary == null
          || primary.route() == null
          || !routes.add(primary.route())
          || edge == null
          || !edge.source().equals(primary.route().checkpoint())
          || !edge.signals().contains(primary.route().signal())
          || (nodes.get(edge.destination()).checkpoint().type() != WorkflowGraph.Type.HUMAN
              && nodes.get(edge.destination()).checkpoint().type() != WorkflowGraph.Type.END))
        addShapeIssue(issues, "INVALID_PRIMARY", Map.of("field", "primaryRoutes[" + index + "]"));
    }
    if (!issues.isEmpty()) throw shapeProblem(issues);
  }

  private static void addShapeIssue(
      List<Diagnostic> issues, String code, Map<String, Object> references) {
    var problem = invalid(code, references);
    issues.add(new Diagnostic(code, "ERROR", problem.getMessage(), references));
  }

  private static void addCheckpointFieldIssue(
      List<Diagnostic> issues, String checkpoint, int index, String field) {
    addShapeIssue(
        issues,
        "INVALID_CHECKPOINT_SETTINGS",
        Map.of("checkpoint", checkpoint, "field", "nodes[" + index + "]." + field));
  }

  private static Map<String, Object> edgeReferences(
      WorkflowGraph.Edge edge, int index, Map<String, Node> nodes) {
    var references = new HashMap<String, Object>();
    references.put("field", "edges[" + index + "]");
    if (edge == null) return references;
    if (edge.key() != null && !edge.key().isBlank()) references.put("edge", edge.key());
    if (nodes.containsKey(edge.source())) references.put("checkpoint", edge.source());
    if (edge.signals() != null && !edge.signals().isEmpty())
      references.put("signal", edge.signals().stream().sorted().findFirst().orElseThrow().name());
    return Map.copyOf(references);
  }

  private static DesignProblem shapeProblem(List<Diagnostic> issues) {
    var first = issues.getFirst();
    var properties = new HashMap<String, Object>(first.references());
    properties.put("diagnostics", List.copyOf(issues));
    return new DesignProblem(first.code(), first.explanation(), properties);
  }

  private void checkSelectorScope(EffectiveAuthority actor, Definition definition) {
    var mapper = new tools.jackson.databind.json.JsonMapper();
    Set<UUID> checked = new HashSet<>();
    for (var node : definition.nodes()) {
      if (node.recipientSelector() == null) continue;
      var targets = mapper.readTree(node.recipientSelector()).get("accountIds");
      if (targets == null) continue;
      for (var id : targets) {
        UUID accountId = UUID.fromString(id.stringValue());
        if (!checked.add(accountId)) continue;
        Actor recipient;
        try {
          recipient = staffingActor(accountId);
        } catch (DesignProblem unavailable) {
          throw invalid("INELIGIBLE_OCCUPANT", Map.of("checkpoint", node.checkpoint().key()));
        }
        if (!recipient.ordinary()
            || !actor.scope().includesUnit(actor.unitId(), recipient.unitId()))
          throw invalid("RECIPIENT_OUT_OF_SCOPE", Map.of("checkpoint", node.checkpoint().key()));
      }
    }
  }

  private boolean validSelector(String selector) {
    try {
      var node = new tools.jackson.databind.json.JsonMapper().readTree(selector);
      if (!node.isObject() || node.isEmpty()) return false;
      for (String key : node.propertyNames()) {
        var value = node.get(key);
        switch (key) {
          case "originatingCreator", "actualParticipants" -> {
            if (!value.isBoolean() || !value.booleanValue()) return false;
          }
          case "accountIds", "roleIds" -> {
            if (!value.isArray()
                || value.isEmpty()
                || value.size() > WorkflowGraph.MAX_SELECTOR_ACCOUNTS) return false;
            for (var id : value) {
              if (!id.isString()) return false;
              UUID.fromString(id.stringValue());
            }
          }
          default -> {
            return false;
          }
        }
      }
      return true;
    } catch (tools.jackson.core.JacksonException | IllegalArgumentException ex) {
      return false;
    }
  }

  private void persist(UUID versionId, Definition definition, UUID actorId) {
    var nodes = new HashMap<String, UUID>();
    var types = new HashMap<String, String>();
    var edges = new HashMap<String, WorkflowGraph.Edge>();
    var edgeIds = new HashMap<String, UUID>();
    String snapshot = audit.actorSnapshot(actorId);
    for (Node node : definition.nodes()) {
      var checkpoint = node.checkpoint();
      UUID id = UUID.randomUUID();
      String type = checkpoint.type().name();
      nodes.put(checkpoint.key(), id);
      types.put(checkpoint.key(), type);
      jdbc.update(
          """
          INSERT INTO workflow_checkpoints(id,version_id,client_key,label,checkpoint_type,
            required_role_id,editing_enabled,reference_mode,acknowledgement_mode,recipient_selector,recipient_limit)
          VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?)
          """,
          id,
          versionId,
          checkpoint.key(),
          node.label(),
          type,
          node.requiredRoleId(),
          node.editingEnabled(),
          enumName(node.referenceMode()),
          enumName(node.acknowledgementMode()),
          node.recipientSelector(),
          checkpoint.recipientLimit());
      for (var action : checkpoint.actions()) {
        jdbc.update(
            "INSERT INTO workflow_checkpoint_actions(checkpoint_id,version_id,checkpoint_type,action_kind) VALUES (?,?,?,?)",
            id,
            versionId,
            type,
            action.name());
      }
      for (UUID occupant : node.occupants()) {
        jdbc.update(
            """
            INSERT INTO workflow_staffing(id,version_id,checkpoint_id,checkpoint_type,user_id,assigned_by,actor_snapshot)
            VALUES (?,?,?,?,?,?,?::jsonb)
            """,
            UUID.randomUUID(),
            versionId,
            id,
            type,
            occupant,
            actorId,
            snapshot);
      }
    }
    for (var edge : definition.edges()) {
      UUID id = UUID.randomUUID();
      edges.put(edge.key(), edge);
      edgeIds.put(edge.key(), id);
      UUID source = nodes.get(edge.source());
      UUID target = nodes.get(edge.destination());
      String type = types.get(edge.destination());
      jdbc.update(
          "INSERT INTO workflow_edges(id,version_id,source_id,destination_id,destination_type,client_key) VALUES (?,?,?,?,?,?)",
          id,
          versionId,
          source,
          target,
          type,
          edge.key());
      for (var signal : edge.signals()) {
        jdbc.update(
            "INSERT INTO workflow_edge_signals(edge_id,version_id,source_id,destination_id,destination_type,signal) VALUES (?,?,?,?,?,?)",
            id,
            versionId,
            source,
            target,
            type,
            signal.name());
      }
    }
    for (var primary : definition.primaryRoutes()) {
      var edge = edges.get(primary.edgeKey());
      jdbc.update(
          "INSERT INTO workflow_primary_routes(source_id,version_id,signal,edge_id,destination_type) VALUES (?,?,?,?,?)",
          nodes.get(edge.source()),
          versionId,
          primary.route().signal().name(),
          edgeIds.get(primary.edgeKey()),
          types.get(edge.destination()));
    }
  }

  Definition readDefinition(UUID versionId) {
    var nodes =
        jdbc.query(
            """
            SELECT c.*,ARRAY(SELECT a.action_kind FROM workflow_checkpoint_actions a
              WHERE a.checkpoint_id=c.id) AS actions,
              ARRAY(SELECT user_id FROM workflow_staffing s WHERE s.checkpoint_id=c.id
                AND s.ended_at IS NULL) AS occupants
            FROM workflow_checkpoints c WHERE c.version_id=? ORDER BY c.client_key
            """,
            (rs, n) ->
                new Node(
                    new WorkflowGraph.Checkpoint(
                        rs.getString("client_key"),
                        WorkflowGraph.Type.valueOf(rs.getString("checkpoint_type")),
                        Arrays.stream((String[]) rs.getArray("actions").getArray())
                            .map(WorkflowGraph.Action::valueOf)
                            .collect(Collectors.toSet()),
                        rs.getInt("recipient_limit")),
                    rs.getString("label"),
                    rs.getObject("required_role_id", UUID.class),
                    rs.getBoolean("editing_enabled"),
                    enumValue(ReferenceMode.class, rs.getString("reference_mode")),
                    enumValue(AcknowledgementMode.class, rs.getString("acknowledgement_mode")),
                    rs.getString("recipient_selector"),
                    Set.of((UUID[]) rs.getArray("occupants").getArray())),
            versionId);
    var edges =
        jdbc.query(
            """
            SELECT e.client_key,s.client_key,d.client_key,ARRAY(SELECT es.signal
              FROM workflow_edge_signals es WHERE es.edge_id=e.id)
            FROM workflow_edges e JOIN workflow_checkpoints s ON s.id=e.source_id
            JOIN workflow_checkpoints d ON d.id=e.destination_id WHERE e.version_id=? ORDER BY e.client_key
            """,
            (rs, n) ->
                new WorkflowGraph.Edge(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getString(3),
                    Arrays.stream((String[]) rs.getArray(4).getArray())
                        .map(WorkflowGraph.Signal::valueOf)
                        .collect(Collectors.toSet())),
            versionId);
    var primary =
        jdbc.query(
            """
            SELECT s.client_key,p.signal,e.client_key FROM workflow_primary_routes p
            JOIN workflow_edges e ON e.id=p.edge_id JOIN workflow_checkpoints s ON s.id=p.source_id
            WHERE p.version_id=? ORDER BY s.client_key,p.signal
            """,
            (rs, n) ->
                new Primary(
                    new WorkflowGraph.RouteKey(
                        rs.getString(1), WorkflowGraph.Signal.valueOf(rs.getString(2))),
                    rs.getString(3)),
            versionId);
    return jdbc.queryForObject(
        "SELECT history_policy,resubmission_policy FROM workflow_versions WHERE id=?",
        (rs, n) ->
            new Definition(
                nodes,
                edges,
                primary,
                HistoryPolicy.valueOf(rs.getString(1)),
                ResubmissionPolicy.valueOf(rs.getString(2))),
        versionId);
  }

  private UUID insertDraft(UUID workflowId, int number) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO workflow_versions(id,workflow_id,version_number,activated_at,definition_format,lifecycle)
        VALUES (?,?,?,NULL,'DAG','DRAFT')
        """,
        id,
        workflowId,
        number);
    return id;
  }

  private EffectiveAuthority authorize(UUID actorId, UUID workflowId, String capability) {
    guard.acquire(false);
    var actor = authority.read(actorId);
    boolean scoped =
        workflowId == null
            ? actor.scope().workflowMode() == WorkflowMode.ALL_WORKFLOWS
            : actor.scope().includesWorkflow(workflowId);
    if (!actor.available()
        || actor.mustChangePassword()
        || actor.system()
        || !actor.capabilities().contains(capability)
        || !scoped) throw new ContractProblem(CommonErrors.FORBIDDEN);
    return actor;
  }

  private Identity lockIdentity(UUID workflowId) {
    var identities =
        jdbc.query(
            "SELECT version,terminated_at IS NOT NULL FROM workflows WHERE id=? FOR UPDATE",
            (rs, n) -> new Identity(rs.getLong(1), rs.getBoolean(2)),
            workflowId);
    if (identities.isEmpty()) throw missing();
    Identity identity = identities.getFirst();
    if (identity.terminated()) throw conflict("WORKFLOW_TERMINATED");
    return identity;
  }

  private Draft lockVersion(UUID workflowId, UUID versionId) {
    var drafts =
        jdbc.query(
            "SELECT version,lifecycle FROM workflow_versions WHERE id=? AND workflow_id=? AND definition_format='DAG' FOR UPDATE",
            (rs, n) -> new Draft(rs.getLong(1), rs.getString(2)),
            versionId,
            workflowId);
    if (drafts.isEmpty()) throw missing();
    return drafts.getFirst();
  }

  private void requireDraft(UUID workflowId, UUID versionId, long expectedVersion) {
    Draft draft = lockVersion(workflowId, versionId);
    if (!"DRAFT".equals(draft.lifecycle())) throw conflict("VERSION_IMMUTABLE");
    if (draft.version() != expectedVersion) throw conflict("STALE_VERSION");
  }

  private UUID recordChange(
      UUID actorId, UUID workflowId, UUID versionId, String kind, String reason) {
    String snapshot = audit.actorSnapshot(actorId);
    UUID id = UUID.randomUUID();
    String context = "{\"versionId\":\"" + versionId + "\"}";
    jdbc.update(
        """
        INSERT INTO workflow_changes(id,workflow_id,version_id,actor_user_id,change_kind,reason,actor_snapshot,context)
        VALUES (?,?,?,?,?,?,?::jsonb,?::jsonb)
        """,
        id,
        workflowId,
        versionId,
        actorId,
        kind,
        reason,
        snapshot,
        context);
    audit.append(
        UUID.randomUUID(),
        actorId,
        false,
        kind,
        "workflow",
        workflowId,
        reason,
        snapshot,
        context,
        List.of());
    return id;
  }

  private static String enumName(Enum<?> value) {
    return value == null ? null : value.name();
  }

  private static <T extends Enum<T>> T enumValue(Class<T> type, String value) {
    return value == null ? null : Enum.valueOf(type, value);
  }

  private static ContractProblem invalid(String code) {
    return invalid(code, Map.of());
  }

  private static ContractProblem invalid(String code, Map<String, Object> references) {
    String explanation =
        switch (code) {
          case "MISSING_PRIMARY" -> "Choose one continuing Human or End route for this action.";
          case "INVALID_PRIMARY" ->
              "The continuing route must match its source action and lead to a Human or End checkpoint.";
          case "MISSING_ENTRY" -> "Add at least one Entry checkpoint.";
          case "UNREACHABLE_CHECKPOINT" ->
              "Connect each listed checkpoint to a path starting at an Entry.";
          case "CYCLE" ->
              "Remove the circular connection; a workflow must not return to an earlier checkpoint.";
          case "HUMAN_ACTIONS" -> "Enable at least one action on this Human checkpoint.";
          case "ENTRY_ACTIONS" -> "An Entry checkpoint must have the Submit action.";
          case "AUTOMATIC_ACTIONS" -> "Automatic checkpoints cannot have employee actions.";
          case "INVALID_EDGE" -> "Review the connection definition.";
          case "INVALID_EDGE_KEY" -> "Provide a unique connection key of at most 100 characters.";
          case "UNKNOWN_EDGE_ENDPOINT" ->
              "Choose source and destination checkpoints in this definition.";
          case "SELF_EDGE" -> "Choose a different destination checkpoint.";
          case "MISSING_EDGE_SIGNAL" -> "Choose at least one signal for this connection.";
          case "INCOMING_ENTRY_EDGE" -> "Remove the connection into this Entry checkpoint.";
          case "DUPLICATE_EDGE_KEY" -> "Choose a unique connection key.";
          case "DUPLICATE_DESTINATION" ->
              "Keep only one connection between each source and destination checkpoint.";
          case "UNSUPPORTED_SIGNAL" ->
              "Choose a signal produced by an enabled action on the source checkpoint.";
          case "SECONDARY_END" -> "Only the continuing route may lead to an End checkpoint.";
          case "FAN_OUT_LIMIT" -> "Reduce the number of actionable destinations for this action.";
          case "INSTANCE_LIMIT" ->
              "Reduce the branching paths; this workflow can create too many Letter instances.";
          case "DELIVERY_LIMIT" ->
              "Reduce delivery recipients or branching to stay within the delivery limit.";
          case "RECIPIENT_LIMIT" -> "Reduce the recipients or correct the recipient limit.";
          case "INVALID_CHECKPOINT_SETTINGS" ->
              "Check the required role, editing permission, delivery settings and recipient configuration for this checkpoint.";
          case "INVALID_CHECKPOINT_ACTION" ->
              "This checkpoint type does not support the configured action.";
          case "INVALID_CHECKPOINT", "DUPLICATE_CHECKPOINT" ->
              "Check checkpoint names, types and unique identities.";
          case "INVALID_CHECKPOINT_KEY" ->
              "Provide a non-empty checkpoint key of at most 100 characters.";
          case "DEFINITION_LIMIT" ->
              "Reduce checkpoints, connections or continuing routes to the supported limits.";
          case "CHECKPOINT_COUNT" ->
              "Add a checkpoint or reduce the graph to the supported checkpoint limit.";
          case "EDGE_COUNT" -> "Reduce the number of connections.";
          case "PRIMARY_COUNT" -> "Reduce the number of continuing routes.";
          case "RECIPIENT_OUT_OF_SCOPE" ->
              "Choose recipients within the permitted administrative scope.";
          case "INVALID_SELECTOR" -> "Review the recipient selection for this checkpoint.";
          case "INELIGIBLE_OCCUPANT" -> "The selected account is unavailable for this assignment.";
          case "INVALID_STAFFING_FILTER" -> "Review the staffing filters or selected employee IDs.";
          default -> "Invalid workflow definition. Review the configuration.";
        };
    return new DesignProblem(code, explanation, references);
  }

  private static ContractProblem conflict(String code) {
    var definition = CONFLICT_DEFINITIONS.get(code);
    if (definition == null || definition.status() != HttpStatus.CONFLICT)
      throw new IllegalArgumentException("Unsupported workflow conflict");
    return new ContractProblem(definition);
  }

  private static ContractProblem missing() {
    return new ContractProblem(CONFLICT_DEFINITIONS.get("WORKFLOW_NOT_FOUND"));
  }

  private static ErrorDefinition conflictDefinition(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
