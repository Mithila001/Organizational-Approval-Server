package com.oas.server.user;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowDefinitions.AcknowledgementMode;
import com.oas.server.workflow.definition.WorkflowDefinitions.Definition;
import com.oas.server.workflow.definition.WorkflowDefinitions.HistoryPolicy;
import com.oas.server.workflow.definition.WorkflowDefinitions.Node;
import com.oas.server.workflow.definition.WorkflowDefinitions.Primary;
import com.oas.server.workflow.definition.WorkflowDefinitions.ReferenceMode;
import com.oas.server.workflow.definition.WorkflowDefinitions.ResubmissionPolicy;
import com.oas.server.workflow.definition.WorkflowGraph;
import com.oas.server.workflow.definition.WorkflowGraph.Action;
import com.oas.server.workflow.definition.WorkflowGraph.Type;
import com.oas.server.workflow.execution.GraphDelivery;
import com.oas.server.workflow.execution.GraphExecution.Receipt;
import com.oas.server.workspace.WorkspaceReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Explicit local fixture orchestration. Domain services perform every business mutation. */
@Component
@Profile("dev | demo")
@Order(210)
public class CeylonAxisSeed implements ApplicationRunner {
  private static final String REASON = "Initialize Ceylon Axis development fixtures";
  private static final JsonMapper JSON =
      JsonMapper.builder()
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .build();

  record NodeSpec(
      String key,
      String label,
      Type type,
      String role,
      List<Integer> staff,
      Set<Action> actions,
      boolean editable,
      ReferenceMode reference,
      AcknowledgementMode acknowledgement,
      String selector,
      int limit) {}

  record EdgeSpec(String source, String destination, Action action, boolean primary) {}

  record FlowSpec(
      String key, String name, List<NodeSpec> nodes, List<EdgeSpec> edges, HistoryPolicy history) {}

  record FlowPlan(List<FlowSpec> workflows, FlowSpec orionVariationV2) {}

  record Activity(
      int id,
      String workflow,
      int author,
      String title,
      String body,
      int version,
      String status,
      String pendingCheckpoint,
      String preRejectAt,
      String rejectAt,
      String comment,
      String derivedStatus) {}

  record Resubmission(
      String id, int sourceId, int author, String title, String body, String pendingCheckpoint) {}

  record ActivityPlan(
      List<Activity> letters,
      List<Resubmission> resubmissions,
      Map<String, List<Integer>> acknowledgements) {}

  record Pending(
      UUID letter, UUID task, UUID revision, UUID checkpoint, String key, boolean editable) {}

  private final Environment env;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final TransactionTemplate tx;
  private final WorkflowDefinitions definitions;
  private final GraphLetterActions letters;
  private final LetterService letterService;
  private final AccountLifecycleService accounts;
  private final GraphDelivery delivery;
  private final WorkspaceReader workspaces;

  public CeylonAxisSeed(
      Environment env,
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      PlatformTransactionManager manager,
      WorkflowDefinitions definitions,
      GraphLetterActions letters,
      LetterService letterService,
      AccountLifecycleService accounts,
      GraphDelivery delivery,
      WorkspaceReader workspaces) {
    this.env = env;
    this.jdbc = jdbc;
    this.guard = guard;
    this.tx = new TransactionTemplate(manager);
    this.tx.setTimeout(300);
    this.definitions = definitions;
    this.letters = letters;
    this.letterService = letterService;
    this.accounts = accounts;
    this.delivery = delivery;
    this.workspaces = workspaces;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    String mode = env.getProperty("OAS_DEV_ACTIVITY_MODE", "");
    if (mode.isBlank() || mode.equals("Organization")) return;
    if (!Set.of("Configured", "Full", "Extended").contains(mode)
        || !env.getProperty("OAS_DEV_INIT_ENABLED", Boolean.class, false)
        || !env.getProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", Boolean.class, false)
        || Arrays.stream(env.getActiveProfiles()).anyMatch(p -> p.equals("prod"))
        || !Boolean.TRUE.equals(jdbc.queryForObject(
            "SELECT current_database()=? AND current_user=?", Boolean.class,
            Arrays.asList(env.getActiveProfiles()).contains("demo") ? "oas_demo" : "oas_dev",
            Arrays.asList(env.getActiveProfiles()).contains("demo") ? "oas_demo" : "oas_dev")))
      throw new IllegalStateException(
          "Ceylon Axis activity requires explicit disposable local development initialization");
    Path config =
        Path.of(env.getRequiredProperty("OAS_DEV_INIT_CONFIG")).toAbsolutePath().normalize();
    var organization = DevelopmentInitialization.parse(read(config));
    if (!organization.organization().name().equals("Ceylon Axis Engineering (Pvt) Ltd")
        || organization.employees().size() != 31)
      throw new IllegalStateException(
          "Ceylon Axis activity requires the matching 31-account fixture");
    var plan =
        JSON.readValue(read(config.resolveSibling("dev-workflows.seed.json")), FlowPlan.class);
    var activity =
        JSON.readValue(read(config.resolveSibling("dev-activity.seed.json")), ActivityPlan.class);
    var context = new Context(organization, plan);
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          if (stage() >= 1) return;
          if (count("SELECT count(*) FROM workflows") != 0
              || count("SELECT count(*) FROM letters") != 0)
            throw new IllegalStateException(
                "Activity initialization requires an empty operational fixture");
          context.configure(mode.equals("Configured"));
          mark(1);
        });
    if (!mode.equals("Configured")) {
      tx.executeWithoutResult(
          s -> {
            guard.acquire(true);
            if (stage() >= 2) return;
            context.activity(activity);
            mark(2);
          });
      if (stage() < 3) {
        // Dispatch processing uses its normal independent transactions, after the Letter commits.
        for (int i = 0; i < 50 && pendingDeliveries() > 0; i++) delivery.deliverPending();
        if (pendingDeliveries() != 0)
          throw new IllegalStateException(
              "Fixture deliveries remain pending; inspect server diagnostics and retry explicit initialization");
        tx.executeWithoutResult(
            s -> {
              guard.acquire(true);
              if (stage() >= 3) return;
              context.completeSomeReceipts(activity);
              mark(3);
            });
      }
    }
    if (mode.equals("Extended")) {
      tx.executeWithoutResult(
          s -> {
            guard.acquire(true);
            if (Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT fixture_extended FROM development_initializations WHERE id=1",
                    Boolean.class))) return;
            context.stress();
            context.changeStatus(
                26,
                AccountLifecycleService.Action.SUSPEND,
                "Controlled shared-reviewer suspension exercise");
            jdbc.update("UPDATE development_initializations SET fixture_extended=true WHERE id=1");
          });
    }
    org.slf4j.LoggerFactory.getLogger(getClass())
        .info("Ceylon Axis development fixture initialized: {}", mode);
  }

  private static byte[] read(Path path) throws Exception {
    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 262144)
      throw new IllegalArgumentException("Invalid local fixture file");
    try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
      byte[] data = input.readNBytes(262145);
      if (data.length > 262144)
        throw new IllegalArgumentException("Local fixture file is too large");
      return data;
    }
  }

  private int stage() {
    return jdbc.queryForObject(
        "SELECT fixture_stage FROM development_initializations WHERE id=1", Integer.class);
  }

  private void mark(int stage) {
    jdbc.update("UPDATE development_initializations SET fixture_stage=? WHERE id=1", stage);
  }

  private int count(String sql, Object... args) {
    return jdbc.queryForObject(sql, Integer.class, args);
  }

  private int pendingDeliveries() {
    return count("SELECT count(*) FROM workflow_dispatches WHERE state='PENDING'");
  }

  private UUID uuid(String sql, Object... args) {
    return jdbc.queryForObject(sql, UUID.class, args);
  }

  private long version(UUID user) {
    return jdbc.queryForObject("SELECT version FROM users WHERE id=?", Long.class, user);
  }

  private Actor actor(UUID user) {
    return new Actor(user, count("SELECT credential_version FROM users WHERE id=?", user));
  }

  private final class Context {
    final Map<Integer, UUID> users = new LinkedHashMap<>();
    final Map<String, UUID> roles = new HashMap<>();
    final Map<String, FlowSpec> flows = new LinkedHashMap<>();
    final FlowSpec orionVariationV2;
    final UUID manager;
    final Map<Integer, UUID> originals = new LinkedHashMap<>();

    Context(DevelopmentInitialization.Configuration organization, FlowPlan plan) {
      for (var employee : organization.employees()) {
        int number =
            Integer.parseInt(
                employee.profileValues().get("employee_number").toString().substring(4));
        users.put(number, uuid("SELECT id FROM users WHERE username=?", employee.username()));
      }
      for (var role : organization.roles())
        roles.put(role.key(), uuid("SELECT id FROM roles WHERE role_key=?", role.key()));
      for (var flow : plan.workflows()) flows.put(flow.key(), flow);
      orionVariationV2 = plan.orionVariationV2();
      manager = user(4);
    }

    UUID user(int number) {
      return Objects.requireNonNull(users.get(number), "Unknown fixture employee");
    }

    UUID workflow(String key) {
      return uuid("SELECT id FROM workflows WHERE name=?", flows.get(key).name());
    }

    void configure(boolean publishOrionV2) {
      for (var flow : flows.values()) {
        var created = definitions.create(manager, flow.name());
        save(created.workflowId(), created.versionId(), flow, true);
      }
      if (publishOrionV2) publishOrionVariationV2();
      var defaults =
          Map.of(
              "management_circular", List.of(1, 2, 5, 8, 12, 16, 19),
              "expense_reimbursement", List.of(3, 6, 7, 9, 11, 15, 21),
              "orion_variation", List.of(10, 13, 14, 22, 23, 25, 26),
              "orion_progress", List.of(20, 24),
              "atlas_clearance", List.of(27, 28, 29, 30, 31),
              "safety_audit", List.of(17, 18));
      defaults.forEach(
          (key, employees) -> {
            UUID workflowId = workflow(key);
            for (int employee : employees)
              workspaces.setDefaultWorkflow(actor(user(employee)), workflowId);
          });
    }

    void publishOrionVariationV2() {
      UUID workflow = workflow("orion_variation");
      UUID current = uuid("SELECT current_version_id FROM workflows WHERE id=?", workflow);
      UUID draft = definitions.createDraft(manager, workflow, current, null);
      save(workflow, draft, orionVariationV2, true);
    }

    void changeStatus(int number, AccountLifecycleService.Action action, String reason) {
      UUID target = user(number);
      accounts.change(manager, target, version(target), action, reason, null);
    }

    Definition definition(FlowSpec flow) {
      List<Node> nodes =
          flow.nodes().stream()
              .map(
                  n ->
                      new Node(
                          new WorkflowGraph.Checkpoint(n.key(), n.type(), n.actions(), n.limit()),
                          n.label(),
                          n.role() == null ? null : Objects.requireNonNull(roles.get(n.role())),
                          n.editable(),
                          n.reference(),
                          n.acknowledgement(),
                          n.selector(),
                          n.staff().stream()
                              .map(this::user)
                              .collect(java.util.stream.Collectors.toSet())))
              .toList();
      // Signals sharing endpoints use the same graph edge.
      Map<List<String>, Set<WorkflowGraph.Signal>> signals = new LinkedHashMap<>();
      List<Primary> primary = new ArrayList<>();
      for (var e : flow.edges()) {
        var key = List.of(e.source(), e.destination());
        signals.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).add(e.action().signal);
        if (e.primary())
          primary.add(
              new Primary(new WorkflowGraph.RouteKey(e.source(), e.action().signal), edgeKey(key)));
      }
      List<WorkflowGraph.Edge> edges =
          signals.entrySet().stream()
              .map(
                  e ->
                      new WorkflowGraph.Edge(
                          edgeKey(e.getKey()), e.getKey().get(0), e.getKey().get(1), e.getValue()))
              .toList();
      return new Definition(nodes, edges, primary, flow.history(), ResubmissionPolicy.CURRENT);
    }

    String edgeKey(List<String> endpoints) {
      return endpoints.get(0) + "--" + endpoints.get(1);
    }

    void save(UUID workflow, UUID draft, FlowSpec flow, boolean publish) {
      var definition = definition(flow);
      var before = definitions.definition(manager, workflow, draft);
      var preview = definitions.preview(manager, workflow, definition);
      if (!preview.valid())
        throw new IllegalStateException(
            "Invalid fixture workflow " + flow.key() + ": " + preview.diagnostics());
      long revision =
          definitions.replaceDraft(manager, workflow, draft, before.version(), definition, null);
      if (publish) {
        var saved = definitions.definition(manager, workflow, draft);
        definitions.publish(manager, workflow, draft, saved.workflowVersion(), revision, REASON);
      }
    }

    void activity(ActivityPlan plan) {
      List<Activity> items =
          plan.letters().stream().sorted(java.util.Comparator.comparingInt(Activity::id)).toList();
      if (items.size() != 60 || count("SELECT count(*) FROM letters") != 0)
        throw new IllegalStateException("Activity fixture must contain exactly 60 initial Letters");
      for (var item : items) {
        if (item.id() == 25) publishOrionVariationV2();
        FlowSpec flow = flow(item.workflow(), item.version());
        UUID workflowId = workflow(item.workflow());
        UUID authorId = user(item.author());
        Actor author = actor(authorId);
        NodeSpec entry =
            flow.nodes().stream()
                .filter(n -> n.type() == Type.ENTRY && n.staff().contains(item.author()))
                .findFirst()
                .orElseThrow(
                    () ->
                        new IllegalStateException(
                            "Scenario author is not staffed on an Entry: " + item.id()));
        var draft =
            letters.createDraft(
                author, workflowId, new Content(item.title(), item.body(), List.of()));
        originals.put(item.id(), draft.id());
        if (item.status().equals("DRAFT")) continue;
        UUID entryId =
            letters.entries(author, workflowId).stream()
                .filter(e -> e.label().equals(entry.label()) && e.available())
                .findFirst()
                .orElseThrow(
                    () -> new IllegalStateException("Scenario Entry is unavailable: " + item.id()))
                .id();
        Receipt receipt = letters.submit(author, draft.id(), draft.version(), entryId, null);
        flow = flow(item.workflow(), item.version());
        receipt = advance(receipt, item);
        verifyScenario(item, receipt);
      }
      for (var resubmission : plan.resubmissions()) resubmit(resubmission);
      List<Activity> progress =
          items.stream()
              .filter(
                  item -> item.workflow().equals("orion_progress") && item.derivedStatus() != null)
              .toList();
      if (progress.size() != 6
          || count("SELECT count(*) FROM letters WHERE source_relationship='DERIVED'") != 6)
        throw new IllegalStateException(
            "Progress reports did not produce exactly six derived Letters");
      for (Activity source : progress) {
        UUID child =
            uuid(
                "SELECT id FROM letters WHERE source_relationship='DERIVED' AND source_letter_id=?",
                originals.get(source.id()));
        if (!source.derivedStatus().equals("PENDING")) {
          Pending task = pending(child);
          Action action = source.derivedStatus().equals("REJECTED") ? Action.REJECT : Action.VERIFY;
          Receipt result = act(task, action, source);
          if (!source.derivedStatus().equals("REJECTED") && result.taskId() != null)
            throw new IllegalStateException("Procurement review did not complete: " + source.id());
        }
        if (source.derivedStatus().equals("REJECTED")
            && count("SELECT count(*) FROM letters WHERE id=? AND final_outcome='REJECTED'", child)
                != 1)
          throw new IllegalStateException("Procurement follow-up was not rejected: " + source.id());
      }
      if (count("SELECT count(*) FROM letters WHERE source_relationship='RESUBMISSION'") != 2)
        throw new IllegalStateException("Fixture must create exactly two linked resubmissions");
      verifyOriginalCounts();
    }

    FlowSpec flow(String key, int version) {
      if (key.equals("orion_variation") && version == 2) return orionVariationV2;
      return Objects.requireNonNull(flows.get(key), "Unknown workflow fixture key");
    }

    void resubmit(Resubmission source) {
      UUID sourceLetter = originals.get(source.sourceId());
      UUID revision = uuid("SELECT current_revision_id FROM letters WHERE id=?", sourceLetter);
      Actor author = actor(user(source.author()));
      var draft = letters.resubmitDraft(author, sourceLetter, revision);
      var revised =
          letters.saveDraft(
              author,
              draft.id(),
              draft.version(),
              new Content(source.title(), source.body(), List.of()));
      UUID entry =
          letters.entries(author, revised.workflowId()).stream()
              .filter(GraphLetterActions.Entry::available)
              .findFirst()
              .orElseThrow()
              .id();
      Receipt receipt = letters.submit(author, revised.id(), revised.version(), entry, null);
      String workflowKey = source.id().equals("R02") ? "orion_variation" : "expense_reimbursement";
      int version = source.id().equals("R02") ? 2 : 1;
      Activity target =
          new Activity(
              0,
              workflowKey,
              source.author(),
              source.title(),
              source.body(),
              version,
              "PENDING",
              source.pendingCheckpoint(),
              null,
              null,
              null,
              null);
      advance(receipt, target);
      if (count(
              "SELECT count(*) FROM letters WHERE id=? AND source_relationship='RESUBMISSION' AND source_letter_id=?",
              revised.id(),
              sourceLetter)
          != 1)
        throw new IllegalStateException("Resubmission provenance was not recorded: " + source.id());
    }

    Receipt advance(Receipt receipt, Activity target) {
      boolean preRejectApplied = false;
      for (int i = 0; i < 30 && receipt.taskId() != null; i++) {
        Pending task = pending(receipt.letterId());
        if (target.pendingCheckpoint() != null && task.key().equals(target.pendingCheckpoint()))
          return receipt;
        Action action;
        if (!preRejectApplied && task.key().equals(target.preRejectAt())) {
          action = Action.REJECT;
          preRejectApplied = true;
        } else if (target.rejectAt() != null && task.key().equals(target.rejectAt())) {
          receipt = act(task, Action.REJECT, target);
          if (!receipt.state().equals("REJECTED"))
            throw new IllegalStateException("Expected final rejection at " + task.key());
          return receipt;
        } else if (task.key().equals("correction") && preRejectApplied) {
          action = Action.SUBMIT;
        } else if (hasAction(task, Action.VERIFY)) {
          action = Action.VERIFY;
        } else if (hasAction(task, Action.APPROVE)) {
          action = Action.APPROVE;
        } else if (hasAction(task, Action.SUBMIT)) {
          action = Action.SUBMIT;
        } else {
          throw new IllegalStateException(
              "No configured action for scenario " + target.id() + " at " + task.key());
        }
        receipt = act(task, action, target);
      }
      if (receipt.taskId() != null)
        throw new IllegalStateException("Scenario did not reach its target: " + target.id());
      return receipt;
    }

    void verifyScenario(Activity item, Receipt receipt) {
      String outcome =
          item.status().equals("APPROVED")
              ? "APPROVED"
              : item.status().equals("REJECTED")
                  ? "REJECTED"
                  : item.status().equals("DONE") ? "NEUTRAL" : null;
      if (outcome != null
          && count(
                  "SELECT count(*) FROM letters WHERE id=? AND final_outcome=?",
                  receipt.letterId(),
                  outcome)
              != 1)
        throw new IllegalStateException(
            "Scenario final outcome differs from the plan: " + item.id());
      if (item.pendingCheckpoint() != null
          && !pending(receipt.letterId()).key().equals(item.pendingCheckpoint()))
        throw new IllegalStateException(
            "Scenario is pending at the wrong checkpoint: " + item.id());
    }

    Pending pending(UUID letter) {
      return jdbc.queryForObject(
          """
          SELECT t.letter_id,t.id,t.input_revision_id,t.checkpoint_id,c.client_key,c.editing_enabled
          FROM workflow_tasks t JOIN workflow_checkpoints c ON c.id=t.checkpoint_id
          WHERE t.letter_id=? AND t.state='PENDING'
          """,
          (rs, n) ->
              new Pending(
                  rs.getObject(1, UUID.class),
                  rs.getObject(2, UUID.class),
                  rs.getObject(3, UUID.class),
                  rs.getObject(4, UUID.class),
                  rs.getString(5),
                  rs.getBoolean(6)),
          letter);
    }

    boolean hasAction(Pending task, Action action) {
      return count(
              "SELECT count(*) FROM workflow_checkpoint_actions WHERE checkpoint_id=? AND action_kind=?",
              task.checkpoint(),
              action.name())
          > 0;
    }

    Receipt act(Pending task, Action action, Activity scenario) {
      FlowSpec flow = flow(scenario.workflow(), scenario.version());
      NodeSpec checkpoint =
          flow.nodes().stream()
              .filter(node -> node.key().equals(task.key()))
              .findFirst()
              .orElseThrow(
                  () -> new IllegalStateException("Unknown fixture checkpoint " + task.key()));
      int actorNumber = checkpoint.staff().getFirst();
      if (checkpoint.staff().size() > 1)
        actorNumber = checkpoint.staff().get(scenario.id() % 2 == 1 ? 0 : 1);
      String facts = (scenario.title() + " " + scenario.body()).toLowerCase(java.util.Locale.ROOT);
      if (task.key().equals("financial")) actorNumber = 10;
      if (task.key().equals("technical")) {
        if (facts.contains("structural") || facts.contains("civil")) actorNumber = 13;
        else if (facts.contains("mep")
            || facts.contains("electrical")
            || facts.contains("mechanical")) actorNumber = 14;
      }
      Content content = null;
      if (task.key().equals("correction") && action == Action.SUBMIT) {
        String correction =
            switch (scenario.id()) {
              case 54 ->
                  "Corrected index includes references to the obsolete document revisions for reconciliation.";
              case 57 -> "The completion reference is now included in the corrective evidence.";
              case 58 ->
                  "The revised evidence still lacks confirmation of the required training record.";
              default -> "The requested evidence clarification has been added for recheck.";
            };
        var latest = letterService.latest(task.letter());
        content =
            new Content(
                latest.content().title(), latest.content().body() + "\n\n" + correction, List.of());
      } else if (scenario.id() == 4 && task.key().equals("review") && action == Action.VERIFY) {
        var latest = letterService.latest(task.letter());
        content =
            new Content(
                latest.content().title(),
                latest.content().body()
                    + "\n\nAccounts verification: receipt totals reconciled to LKR 18,450.",
                List.of());
      }
      String reason =
          action == Action.REJECT
              ? scenario.comment() == null
                  ? "Supplier delivery dates are not confirmed."
                  : scenario.comment()
              : action == Action.SUBMIT
                  ? null
                  : action == Action.VERIFY
                      ? "Reviewed against the stated request details."
                      : "Authorized through the assigned decision checkpoint.";
      return letters.act(
          actor(user(actorNumber)),
          task.letter(),
          task.task(),
          task.revision(),
          action,
          content,
          reason);
    }

    void verifyOriginalCounts() {
      String base = " FROM letters l WHERE l.source_relationship IS NULL AND ";
      if (count("SELECT count(*)" + base + "true") != 60
          || count(
                  "SELECT count(*)"
                      + base
                      + "EXISTS(SELECT 1 FROM letter_drafts d WHERE d.letter_id=l.id)")
              != 8
          || count("SELECT count(*)" + base + "l.final_outcome='APPROVED'") != 9
          || count("SELECT count(*)" + base + "l.final_outcome='REJECTED'") != 9
          || count("SELECT count(*)" + base + "l.final_outcome='NEUTRAL'") != 14
          || count(
                  "SELECT count(*)"
                      + base
                      + "EXISTS(SELECT 1 FROM workflow_tasks t WHERE t.letter_id=l.id AND t.state='PENDING')")
              != 20
          || count("SELECT count(*) FROM letters") != 68
          || count("SELECT count(*) FROM workflows") != 6
          || count("SELECT count(*) FROM workflow_versions WHERE lifecycle='PUBLISHED'") != 7
          || count(
                  "SELECT count(*) FROM workflow_instances i JOIN workflows w ON w.id=i.workflow_id JOIN letters l ON l.id=i.letter_id JOIN letter_revisions r ON r.id=l.current_revision_id WHERE w.name=? AND i.state='ACTIVE' AND r.title IN (?,?)",
                  flows.get("orion_variation").name(),
                  "Relocation of Level 2 electrical distribution panel",
                  "Revised basement drainage route")
              != 2)
        throw new IllegalStateException(
            "Persisted Letter, workflow or version counts differ from the showcase plan");
      UUID variation = workflow("orion_variation");
      if (count(
              "SELECT count(*) FROM workflow_instances i JOIN workflows w ON w.id=i.workflow_id JOIN workflow_versions v ON v.id=i.version_id WHERE w.id=? AND v.version_number=1 AND i.state='ACTIVE' AND EXISTS(SELECT 1 FROM workflow_tasks t WHERE t.instance_id=i.id AND t.state='PENDING')",
              variation)
          != 2) throw new IllegalStateException("Orion V1 must retain two active pinned Letters");
      if (count(
              "SELECT count(*) FROM workflow_versions v JOIN workflows w ON w.id=v.workflow_id WHERE w.id=? AND v.lifecycle='PUBLISHED' AND v.version_number=2 AND w.current_version_id=v.id AND NOT v.source_admission",
              variation)
          != 1)
        throw new IllegalStateException("Orion V2 must be current and disallow source admission");
    }

    void completeSomeReceipts(ActivityPlan plan) {
      plan.acknowledgements()
          .forEach(
              (source, recipients) -> {
                UUID letter = Objects.requireNonNull(originals.get(Integer.parseInt(source)));
                for (int employee : recipients) {
                  UUID acknowledgement =
                      jdbc
                          .queryForList(
                              """
                          SELECT a.id FROM workflow_personal_acknowledgements a
                          JOIN workflow_dispatches d ON d.id=a.dispatch_id
                          WHERE d.letter_id=? AND a.user_id=? AND a.acknowledged_at IS NULL
                          """,
                              UUID.class,
                              letter,
                              user(employee))
                          .stream()
                          .findFirst()
                          .orElseThrow(
                              () ->
                                  new IllegalStateException(
                                      "Expected personal receipt is unavailable for Letter "
                                          + source));
                  delivery.acknowledge(
                      user(employee),
                      actor(user(employee)).credentialVersion(),
                      acknowledgement,
                      null);
                }
              });
      if (count(
                  "SELECT count(*) FROM workflow_personal_acknowledgements WHERE acknowledged_at IS NOT NULL")
              != 27
          || count(
                  "SELECT count(*) FROM workflow_personal_acknowledgements WHERE acknowledged_at IS NULL")
              != 27)
        throw new IllegalStateException(
            "Expected 27 completed and 27 outstanding personal receipts");
    }

    void stress() {
      List<NodeSpec> nodes = new ArrayList<>();
      List<EdgeSpec> edges = new ArrayList<>();
      nodes.add(
          new NodeSpec(
              "entry_a",
              "Major project request",
              Type.ENTRY,
              "officer",
              List.of(3, 6, 7, 11, 15, 18),
              Set.of(Action.SUBMIT),
              false,
              null,
              null,
              null,
              0));
      nodes.add(
          new NodeSpec(
              "entry_b",
              "Commercial submission",
              Type.ENTRY,
              "officer",
              List.of(21, 23, 24, 28, 29, 3),
              Set.of(Action.SUBMIT),
              false,
              null,
              null,
              null,
              0));
      edges.add(new EdgeSpec("entry_a", "stage_1", Action.SUBMIT, true));
      edges.add(new EdgeSpec("entry_b", "stage_1", Action.SUBMIT, true));
      String[] labels = {
        "Scope verification",
        "Design coordination",
        "Safety assessment",
        "Financial review",
        "Quality review",
        "Procurement review",
        "Programme review",
        "Contract assessment"
      };
      List<Integer> reviewers = List.of(9, 10, 13, 14, 17, 20, 25, 26, 30, 31);
      for (int i = 1; i <= 96; i++) {
        String key = "stage_" + i;
        boolean last = i == 96;
        Action action = last ? Action.APPROVE : Action.VERIFY;
        nodes.add(
            new NodeSpec(
                key,
                last ? "Executive authorization" : labels[(i - 1) % labels.length] + " " + i,
                Type.HUMAN,
                last ? "executive" : "reviewer",
                last ? List.of(1, 2) : List.of(reviewers.get((i - 1) % reviewers.size())),
                Set.of(action, Action.REJECT),
                !last,
                null,
                null,
                null,
                0));
        edges.add(new EdgeSpec(key, last ? "approved" : "stage_" + (i + 1), action, true));
        edges.add(new EdgeSpec(key, "rejected", Action.REJECT, true));
      }
      for (int i = 2; i <= 8; i++)
        edges.add(new EdgeSpec("stage_1", "stage_" + (i + 1), Action.VERIFY, false));
      nodes.add(
          new NodeSpec(
              "approved",
              "Approved",
              Type.END,
              null,
              List.of(),
              Set.of(),
              false,
              null,
              null,
              null,
              0));
      nodes.add(
          new NodeSpec(
              "rejected",
              "Rejected",
              Type.END,
              null,
              List.of(),
              Set.of(),
              false,
              null,
              null,
              null,
              0));
      var flow =
          new FlowSpec(
              "stress",
              "Major Project Authorization",
              nodes,
              edges,
              HistoryPolicy.FULL_COMMITTED_HISTORY);
      var created = definitions.create(manager, flow.name());
      save(created.workflowId(), created.versionId(), flow, false);
    }
  }
}
