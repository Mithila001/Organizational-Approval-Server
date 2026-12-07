package com.oas.server.user;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.notification.NotificationService;
import com.oas.server.orchestration.GraphLetterActions;
import com.oas.server.security.AdministrativeScope;
import com.oas.server.security.AdministrativeScope.WorkflowMode;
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
@Profile("dev")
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

  record FlowPlan(List<FlowSpec> workflows, FlowSpec procurementV2) {}

  enum State {
    DRAFT,
    REVIEW,
    APPROVAL,
    APPROVED,
    REJECTED
  }

  record Activity(String workflow, String title, String body, State state) {}

  record Pending(UUID letter, UUID task, UUID revision, UUID checkpoint, boolean editable) {}

  record Owned(UUID owner, UUID id) {}

  record Rejected(Actor author, Receipt receipt) {}

  private final Environment env;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final TransactionTemplate tx;
  private final WorkflowDefinitions definitions;
  private final GraphLetterActions letters;
  private final LetterService letterService;
  private final IdentityConfigurationService identities;
  private final AccountLifecycleService accounts;
  private final GraphDelivery delivery;
  private final NotificationService notifications;

  public CeylonAxisSeed(
      Environment env,
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      PlatformTransactionManager manager,
      WorkflowDefinitions definitions,
      GraphLetterActions letters,
      LetterService letterService,
      IdentityConfigurationService identities,
      AccountLifecycleService accounts,
      GraphDelivery delivery,
      NotificationService notifications) {
    this.env = env;
    this.jdbc = jdbc;
    this.guard = guard;
    this.tx = new TransactionTemplate(manager);
    this.tx.setTimeout(300);
    this.definitions = definitions;
    this.letters = letters;
    this.letterService = letterService;
    this.identities = identities;
    this.accounts = accounts;
    this.delivery = delivery;
    this.notifications = notifications;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    String mode = env.getProperty("OAS_DEV_ACTIVITY_MODE", "");
    if (mode.isBlank() || mode.equals("Organization")) return;
    if (!Set.of("Configured", "Full", "Extended").contains(mode)
        || !env.getProperty("OAS_DEV_INIT_ENABLED", Boolean.class, false)
        || !env.getProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", Boolean.class, false)
        || Arrays.stream(env.getActiveProfiles())
            .anyMatch(p -> p.equals("demo") || p.equals("prod"))
        || !Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT current_database()='oas_dev' AND current_user='oas_dev'", Boolean.class)))
      throw new IllegalStateException(
          "Ceylon Axis activity requires explicit disposable local development initialization");
    Path config =
        Path.of(env.getRequiredProperty("OAS_DEV_INIT_CONFIG")).toAbsolutePath().normalize();
    var organization = DevelopmentInitialization.parse(read(config));
    if (!organization.organization().name().equals("Ceylon Axis Engineering (Pvt) Ltd")
        || organization.employees().size() != 40)
      throw new IllegalStateException(
          "Ceylon Axis activity requires the matching 40-account fixture");
    var plan =
        JSON.readValue(read(config.resolveSibling("dev-workflows.seed.json")), FlowPlan.class);
    var activity =
        JSON.readValue(read(config.resolveSibling("dev-activity.seed.json")), Activity[].class);
    var context = new Context(organization, plan);
    tx.executeWithoutResult(
        s -> {
          guard.acquire(true);
          if (stage() >= 1) return;
          if (count("SELECT count(*) FROM workflows") != 0
              || count("SELECT count(*) FROM letters") != 0)
            throw new IllegalStateException(
                "Activity initialization requires an empty operational fixture");
          context.configure();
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
              context.completeSomeReceipts();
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
                15,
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
    final FlowSpec procurementV2;
    final UUID system;
    final UUID manager;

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
      procurementV2 = plan.procurementV2();
      system = uuid("SELECT id FROM users WHERE principal_kind='SUPER_USER'");
      manager = user(1);
    }

    UUID user(int number) {
      return Objects.requireNonNull(users.get(number), "Unknown fixture employee");
    }

    UUID workflow(String key) {
      return uuid("SELECT id FROM workflows WHERE name=?", flows.get(key).name());
    }

    void configure() {
      // Overrides precede staffing: safety approval requires Saman's effective edit capability.
      override(12, "letter.acknowledge", AccountLifecycleService.Effect.ALLOW);
      override(18, "letter.delete_draft", AccountLifecycleService.Effect.DENY);
      override(38, "letter.resubmit", AccountLifecycleService.Effect.DENY);
      override(32, "letter.edit", AccountLifecycleService.Effect.ALLOW);
      for (var flow : flows.values()) {
        var created = definitions.create(manager, flow.name());
        save(created.workflowId(), created.versionId(), flow, true);
      }
      scope(
          20,
          AdministrativeScope.UnitMode.OWN_AND_SELECTED,
          Set.of(
              uuid("SELECT id FROM organizational_units WHERE name=?", "Engineering & Projects")),
          Set.of(workflow("procurement"), workflow("technical")));
      scope(
          3,
          AdministrativeScope.UnitMode.ALL_UNITS,
          Set.of(),
          Set.of(workflow("general"), workflow("procurement"), workflow("technical")));
      scope(
          4,
          AdministrativeScope.UnitMode.OWN_AND_SELECTED,
          Set.of(
              uuid("SELECT id FROM organizational_units WHERE name=?", "Engineering & Projects")),
          Set.of(workflow("general"), workflow("procurement")));
      changeStatus(29, AccountLifecycleService.Action.DISABLE, "Inactive site supervisor fixture");
      // Explicit fixture preferences. Normal account creation leaves the column null.
      var defaults =
          Map.of(
              "general", List.of(6, 9, 12, 14, 24),
              "procurement",
                  List.of(
                      8, 10, 13, 15, 16, 18, 19, 21, 22, 23, 25, 27, 30, 33, 34, 36, 37, 38, 39,
                      40),
              "technical", List.of(7, 11, 17, 26, 28, 31, 32, 35));
      defaults.forEach(
          (key, employees) -> {
            UUID workflowId = workflow(key);
            for (int employee : employees)
              jdbc.update(
                  "UPDATE users SET default_workflow_id=? WHERE id=?", workflowId, user(employee));
          });
    }

    void override(int number, String capability, AccountLifecycleService.Effect effect) {
      UUID target = user(number);
      accounts.override(
          manager,
          target,
          version(target),
          List.of(new AccountLifecycleService.Override(capability, effect)),
          REASON);
    }

    void scope(
        int number, AdministrativeScope.UnitMode unitMode, Set<UUID> units, Set<UUID> workflows) {
      UUID target = user(number);
      identities.scope(
          system,
          target,
          version(target),
          new AdministrativeScope(unitMode, units, WorkflowMode.SELECTED_WORKFLOWS, workflows),
          REASON);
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

    void activity(Activity[] items) {
      if (items.length != 60 || count("SELECT count(*) FROM letters") != 0)
        throw new IllegalStateException("Activity fixture must contain exactly 60 initial Letters");
      Map<String, Integer> index = new HashMap<>();
      List<Rejected> rejected = new ArrayList<>();
      for (var item : items) {
        int i = index.merge(item.workflow(), 1, Integer::sum) - 1;
        UUID workflow = workflow(item.workflow());
        FlowSpec flow = flows.get(item.workflow());
        if (item.workflow().equals("procurement") && i == 12) {
          UUID current = uuid("SELECT current_version_id FROM workflows WHERE id=?", workflow);
          UUID next = definitions.createDraft(manager, workflow, current, null);
          save(workflow, next, procurementV2, true);
        }
        if (item.workflow().equals("procurement") && i >= 12) flow = procurementV2;
        var entries = flow.nodes().stream().filter(n -> n.type() == Type.ENTRY).toList();
        var entry = entries.get(i % entries.size());
        int employee = entry.staff().get((i / entries.size()) % entry.staff().size());
        // Select a different entry occupant if this rejected Letter is intended for resubmission.
        if (item.state() == State.REJECTED && employee == 38) employee = entry.staff().getFirst();
        Actor author = actor(user(employee));
        var draft =
            letters.createDraft(
                author, workflow, new Content(item.title(), item.body(), List.of()));
        if (item.state() == State.DRAFT) continue;
        UUID entryId =
            letters.entries(author, workflow).stream()
                .filter(e -> e.label().equals(entry.label()) && e.available())
                .findFirst()
                .orElseThrow()
                .id();
        Receipt receipt = letters.submit(author, draft.id(), draft.version(), entryId, null);
        receipt = advance(receipt, item.state(), i);
        if (item.state() == State.REJECTED && !item.workflow().equals("technical"))
          rejected.add(new Rejected(author, receipt));
      }
      if (rejected.size() < 4) throw new IllegalStateException("Missing resubmission sources");
      for (var source : rejected.subList(0, 4)) {
        var draft =
            letters.resubmitDraft(
                source.author(), source.receipt().letterId(), source.receipt().revisionId());
        var revised =
            letters.saveDraft(
                source.author(),
                draft.id(),
                draft.version(),
                new Content(
                    draft.title() + " — revised",
                    draft.body()
                        + "\n\nRevised submission: the requested clarification has been incorporated for further review.",
                    List.of()));
        UUID entry =
            letters.entries(source.author(), revised.workflowId()).stream()
                .filter(GraphLetterActions.Entry::available)
                .findFirst()
                .orElseThrow()
                .id();
        letters.submit(source.author(), revised.id(), revised.version(), entry, null);
      }
      // Complete a subset of independent derived Letters, leaving others actionable.
      List<UUID> branches =
          jdbc.queryForList(
              """
          SELECT l.id FROM letters l JOIN workflow_tasks t ON t.letter_id=l.id AND t.state='PENDING'
          WHERE l.source_relationship='DERIVED' ORDER BY l.created_at,l.id
          """,
              UUID.class);
      for (int i = 0; i < branches.size(); i++) {
        if (i % 3 == 0) continue;
        driveBranch(branches.get(i), i % 3 == 1 ? State.APPROVED : State.REJECTED, i);
      }
      verifyOriginalCounts();
    }

    Receipt advance(Receipt receipt, State target, int index) {
      int reviews = 0;
      for (int i = 0; i < 100 && receipt.taskId() != null; i++) {
        Pending task = pending(receipt.letterId());
        boolean reviewer = hasAction(task, Action.VERIFY);
        if (target == State.REVIEW && reviewer && reviews >= index % 2) return receipt;
        // General and technical flows have one review before approval.
        if (target == State.REVIEW && reviewer && !hasLaterReview(task)) return receipt;
        if (target == State.APPROVAL && !reviewer) return receipt;
        if (target == State.REJECTED && (index % 2 == 0 || !reviewer))
          return act(task, Action.REJECT, index);
        receipt = act(task, reviewer ? Action.VERIFY : Action.APPROVE, index);
        if (reviewer) reviews++;
      }
      return receipt;
    }

    boolean hasLaterReview(Pending task) {
      return count(
              """
          SELECT count(*) FROM workflow_edges e JOIN workflow_checkpoint_actions a
            ON a.checkpoint_id=e.destination_id AND a.action_kind='VERIFY'
          JOIN workflow_primary_routes p ON p.edge_id=e.id AND p.signal='VERIFIED'
          WHERE e.source_id=?
          """,
              task.checkpoint())
          > 0;
    }

    Pending pending(UUID letter) {
      return jdbc.queryForObject(
          """
          SELECT t.letter_id,t.id,t.input_revision_id,t.checkpoint_id,c.editing_enabled
          FROM workflow_tasks t JOIN workflow_checkpoints c ON c.id=t.checkpoint_id
          WHERE t.letter_id=? AND t.state='PENDING'
          """,
          (rs, n) ->
              new Pending(
                  rs.getObject(1, UUID.class),
                  rs.getObject(2, UUID.class),
                  rs.getObject(3, UUID.class),
                  rs.getObject(4, UUID.class),
                  rs.getBoolean(5)),
          letter);
    }

    boolean hasAction(Pending task, Action action) {
      return count(
              "SELECT count(*) FROM workflow_checkpoint_actions WHERE checkpoint_id=? AND action_kind=?",
              task.checkpoint(),
              action.name())
          > 0;
    }

    Receipt act(Pending task, Action action, int index) {
      var occupants =
          jdbc.queryForList(
              """
          SELECT s.user_id FROM workflow_staffing s JOIN users u ON u.id=s.user_id
          JOIN live_accounts a ON a.id=u.id AND NOT a.must_change_password
          WHERE s.checkpoint_id=? AND s.ended_at IS NULL ORDER BY u.username
          """,
              UUID.class,
              task.checkpoint());
      Actor reviewer = actor(occupants.get(Math.floorMod(index, occupants.size())));
      Content content = null;
      if (task.editable() && action == Action.VERIFY && index % 2 == 0) {
        var revision = letterService.latest(task.letter());
        String checkpoint =
            jdbc.queryForObject(
                "SELECT label FROM workflow_checkpoints WHERE id=?",
                String.class,
                task.checkpoint());
        content =
            new Content(
                revision.content().title(),
                revision.content().body()
                    + "\n\n"
                    + checkpoint
                    + ": checked against the current project records and forwarded for the next authorized decision.",
                List.of());
      }
      String reason =
          action == Action.REJECT
              ? "Supporting justification is incomplete; clarify the requested scope before resubmission."
              : action == Action.VERIFY
                  ? "Reviewed against the available project information."
                  : "Authorized within the stated scope.";
      return letters.act(
          reviewer, task.letter(), task.task(), task.revision(), action, content, reason);
    }

    void driveBranch(UUID letter, State target, int index) {
      for (int i = 0; i < 10; i++) {
        var task = pending(letter);
        boolean review = hasAction(task, Action.VERIFY);
        var receipt =
            act(
                task,
                target == State.REJECTED ? Action.REJECT : review ? Action.VERIFY : Action.APPROVE,
                index);
        if (receipt.taskId() == null) return;
      }
      throw new IllegalStateException("Fixture branch did not terminate");
    }

    void verifyOriginalCounts() {
      String base = " FROM letters l WHERE l.source_relationship IS NULL AND ";
      if (count("SELECT count(*)" + base + "true") != 60
          || count(
                  "SELECT count(*)"
                      + base
                      + "EXISTS(SELECT 1 FROM letter_drafts d WHERE d.letter_id=l.id)")
              != 10
          || count("SELECT count(*)" + base + "l.final_outcome='APPROVED'") != 20
          || count("SELECT count(*)" + base + "l.final_outcome='REJECTED'") != 8
          || count(
                  "SELECT count(*)"
                      + base
                      + """
              EXISTS(SELECT 1 FROM workflow_tasks t JOIN workflow_checkpoint_actions a ON a.checkpoint_id=t.checkpoint_id
              WHERE t.letter_id=l.id AND t.state='PENDING' AND a.action_kind='VERIFY')
              """)
              != 12
          || count(
                  "SELECT count(*)"
                      + base
                      + """
              EXISTS(SELECT 1 FROM workflow_tasks t JOIN workflow_checkpoint_actions a ON a.checkpoint_id=t.checkpoint_id
              WHERE t.letter_id=l.id AND t.state='PENDING' AND a.action_kind='APPROVE')
              """)
              != 10)
        throw new IllegalStateException(
            "Initial Letter state counts do not match the fixture plan");
    }

    void completeSomeReceipts() {
      var acknowledgements =
          jdbc.query(
              """
          SELECT user_id,id FROM workflow_personal_acknowledgements WHERE acknowledged_at IS NULL
          ORDER BY user_id,id
          """,
              (rs, n) -> new Owned(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)));
      for (int i = 0; i < acknowledgements.size(); i += 2) {
        var receipt = acknowledgements.get(i);
        delivery.acknowledge(
            receipt.owner(), actor(receipt.owner()).credentialVersion(), receipt.id(), null);
      }
      var unread =
          jdbc.query(
              """
          SELECT recipient_user_id,id FROM notifications WHERE read_at IS NULL ORDER BY recipient_user_id,id
          """,
              (rs, n) -> new Owned(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)));
      for (int i = 0; i < unread.size(); i += 2) {
        var notification = unread.get(i);
        notifications.read(
            notification.owner(),
            actor(notification.owner()).credentialVersion(),
            notification.id());
      }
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
              List.of(12, 13, 18, 24, 25, 27, 28, 36, 38),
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
              "coordinator",
              List.of(8, 10, 11, 22, 23, 26, 34, 35),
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
      List<Integer> reviewers = List.of(14, 16, 17, 30, 31, 39);
      for (int i = 1; i <= 96; i++) {
        String key = "stage_" + i;
        boolean last = i == 96;
        Action action = last ? Action.APPROVE : Action.VERIFY;
        nodes.add(
            new NodeSpec(
                key,
                last ? "Executive authorization" : labels[(i - 1) % labels.length] + " " + i,
                Type.HUMAN,
                last ? "approver" : "reviewer",
                last
                    ? List.of(9, 19, 32, 37, 40)
                    : List.of(reviewers.get((i - 1) % reviewers.size())),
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
