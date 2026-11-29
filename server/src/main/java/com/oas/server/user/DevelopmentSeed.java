package com.oas.server.user;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.letter.LetterService.Content;
import com.oas.server.orchestration.LetterLifecycle;
import com.oas.server.security.AuthenticationService;
import com.oas.server.workflow.WorkflowConfigurationService;
import com.oas.server.workflow.WorkflowTree.Node;
import com.oas.server.workflow.execution.WorkflowExecution.Decision;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("dev & !demo & !prod")
@ConditionalOnProperty(name = "oas.dev.seed", havingValue = "true")
public class DevelopmentSeed implements ApplicationRunner {
  private static final String DATABASE = "jdbc:postgresql://127.0.0.1:5433/oas_dev";
  private static final String MARKER = "development.seed_v1";
  private final Environment environment;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final IdentityBootstrap bootstrap;
  private final IdentityAdminService identity;
  private final AuthenticationService auth;
  private final WorkflowConfigurationService workflows;
  private final LetterService letters;
  private final LetterLifecycle lifecycle;
  private final AuditWriter audit;

  public DevelopmentSeed(
      Environment environment,
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      IdentityBootstrap bootstrap,
      IdentityAdminService identity,
      AuthenticationService auth,
      WorkflowConfigurationService workflows,
      LetterService letters,
      LetterLifecycle lifecycle,
      AuditWriter audit) {
    this.environment = environment;
    this.jdbc = jdbc;
    this.guard = guard;
    this.bootstrap = bootstrap;
    this.identity = identity;
    this.auth = auth;
    this.workflows = workflows;
    this.letters = letters;
    this.lifecycle = lifecycle;
    this.audit = audit;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    if (!Arrays.equals(environment.getActiveProfiles(), new String[] {"dev"})
        || !DATABASE.equals(environment.getProperty("spring.datasource.url"))
        || environment.getProperty("OAS_BOOTSTRAP_ENABLED", Boolean.class, false)
        || !Boolean.TRUE.equals(
            jdbc.execute(
                (ConnectionCallback<Boolean>)
                    connection ->
                        DATABASE.equals(connection.getMetaData().getURL())
                            && "oas_dev".equals(connection.getCatalog())
                            && "oas_dev".equals(connection.getMetaData().getUserName())))
        || !Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT current_user='oas_dev' AND NOT rolsuper FROM pg_roles WHERE rolname=current_user",
                Boolean.class))) {
      throw new IllegalStateException(
          "Development seeding requires the dev profile, bootstrap off, and the approved local oas_dev database and role");
    }
    guard.lock(true);
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM audit_events WHERE action_key=?)",
            Boolean.class,
            MARKER))) {
      LoggerFactory.getLogger(getClass()).info("Development seed already applied");
      return;
    }
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM users UNION ALL SELECT 1 FROM organizational_units
          UNION ALL SELECT 1 FROM roles UNION ALL SELECT 1 FROM workflows UNION ALL SELECT 1 FROM letters)
        """,
            Boolean.class))) {
      throw new IllegalStateException(
          "Development seed conflict: the local database already contains identity, workflow or Letter records");
    }

    String temporary = UUID.randomUUID().toString();
    String password = "DevPassword123";
    bootstrap.createInitialIdentity(
        "admin", "Development Administrator", temporary, "HR", "Executive");
    UUID admin = jdbc.queryForObject("SELECT id FROM users WHERE username='admin'", UUID.class);
    auth.changePassword(admin, temporary, password);
    Map<String, UUID> units = new HashMap<>();
    identity.units(admin, 0, 100).items().forEach(unit -> units.put(unit.name(), unit.id()));
    for (String name : List.of("ICT", "Finance"))
      units.put(name, identity.createUnit(admin, name).id());

    Map<String, UUID> permissions = new HashMap<>();
    identity
        .permissions(admin)
        .forEach(p -> permissions.put((String) p.get("key"), (UUID) p.get("id")));
    UUID hrRole = identity.createRole(admin, "DEV_HR", "HR Administrator").id();
    UUID directorRole = identity.createRole(admin, "DEV_DIRECTOR", "Director").id();
    UUID managerRole = identity.createRole(admin, "DEV_MANAGER", "Manager").id();
    UUID staffRole = identity.createRole(admin, "DEV_STAFF", "Employee").id();
    var participant =
        List.of(permissions.get("letter.review"), permissions.get("letter.acknowledge"));
    for (UUID role : List.of(directorRole, managerRole))
      identity.setRolePermissions(admin, role, participant);
    identity.setRolePermissions(
        admin,
        staffRole,
        List.of(
            participant.getFirst(), participant.getLast(),
            permissions.get("letter.create"), permissions.get("letter.submit")));

    UUID hr =
        account(admin, "hr", "Organization HR", units.get("HR"), hrRole, temporary, password).id();
    UUID hr1 = account(admin, "hr1", "ICT HR", units.get("HR"), hrRole, temporary, password).id();
    identity.setIndividualPermissions(
        admin,
        hr,
        List.of(
                "user.manage",
                "user.transfer",
                "access.grant_individual",
                "access.historical_read_manage",
                "workflow.occupant_manage",
                "workflow.leaf_manage",
                "workflow.pause",
                "audit.read")
            .stream()
            .map(permissions::get)
            .toList());
    identity.setHrScope(admin, hr, "ALL_UNITS", List.of());
    identity.setIndividualPermissions(
        admin,
        hr1,
        List.of(
                "user.manage",
                "access.historical_read_manage",
                "workflow.occupant_manage",
                "audit.read")
            .stream()
            .map(permissions::get)
            .toList());
    identity.setHrScope(admin, hr1, "SELECTED_UNITS", List.of(units.get("ICT")));

    Actor director =
        account(
            admin,
            "director",
            "Executive Director",
            units.get("Executive"),
            directorRole,
            temporary,
            password);
    Actor manager1 =
        account(
            admin, "manager1", "ICT Manager", units.get("ICT"), managerRole, temporary, password);
    Actor manager2 =
        account(
            admin,
            "manager2",
            "Finance Manager",
            units.get("Finance"),
            managerRole,
            temporary,
            password);
    Actor staff1 =
        account(
            admin,
            "staff1",
            "ICT Support Officer",
            units.get("ICT"),
            staffRole,
            temporary,
            password);
    Actor staff2 =
        account(
            admin,
            "staff2",
            "ICT Systems Officer",
            units.get("ICT"),
            staffRole,
            temporary,
            password);
    Actor staff3 =
        account(
            admin,
            "staff3",
            "Finance Officer",
            units.get("Finance"),
            staffRole,
            temporary,
            password);
    Actor staff4 =
        account(
            admin,
            "staff4",
            "Accounts Officer",
            units.get("Finance"),
            staffRole,
            temporary,
            password);
    identity.setIndividualPermissions(
        admin,
        manager1.id(),
        List.of(permissions.get("letter.edit_review"), permissions.get("letter.read_history")));
    identity.setUserHistoricalReading(admin, director.id(), true);

    var workflow =
        workflows.create(
            admin,
            "Development Approval Workflow",
            List.of(
                new Node("director", null, directorRole, director.id()),
                new Node("manager1", "director", managerRole, manager1.id()),
                new Node("manager2", "director", managerRole, manager2.id()),
                new Node("staff1", "manager1", staffRole, staff1.id()),
                new Node("staff2", "manager1", staffRole, staff2.id()),
                new Node("staff3", "manager2", staffRole, staff3.id()),
                new Node("staff4", "manager2", staffRole, staff4.id())));
    workflows.reactivate(
        admin, workflow.id(), workflow.version(), "Open the development approval workflow");

    letters.create(
        staff1,
        "Network maintenance notice",
        "Please review the proposed Saturday maintenance window.");
    submit(
        staff2,
        workflow.id(),
        "Laptop replacement request",
        "Please approve replacement of the failing field laptop.");
    var approved =
        letters.get(
            manager1,
            submit(
                    staff1,
                    workflow.id(),
                    "Backup restoration exercise",
                    "Please approve a restoration exercise next Friday.")
                .id());
    lifecycle.decide(
        manager1,
        approved.id(),
        Decision.VERIFY,
        approved.currentStepId(),
        approved.currentRevisionId(),
        new Content(
            approved.title(),
            approved.body() + "\nICT has confirmed the test environment is available.",
            List.of()),
        null);
    approved = letters.get(director, approved.id());
    lifecycle.decide(
        director,
        approved.id(),
        Decision.APPROVE,
        approved.currentStepId(),
        approved.currentRevisionId(),
        null,
        null);
    var rejected =
        letters.get(
            manager2,
            submit(
                    staff3,
                    workflow.id(),
                    "Quarterly travel advance",
                    "Please approve an advance for the regional office visit.")
                .id());
    lifecycle.decide(
        manager2,
        rejected.id(),
        Decision.REJECT,
        rejected.currentStepId(),
        rejected.currentRevisionId(),
        null,
        "Provide the itinerary and estimated costs.");

    audit.append(
        UUID.randomUUID(), null, true, MARKER, "SYSTEM", null, null, "{}", "{}", List.of());
    LoggerFactory.getLogger(getClass()).info("Development seed applied");
  }

  private Actor account(
      UUID admin,
      String username,
      String name,
      UUID unit,
      UUID role,
      String temporary,
      String password) {
    UUID id = identity.createUser(admin, username, name, unit, role, temporary).id();
    auth.changePassword(id, temporary, password);
    int credentialVersion =
        jdbc.queryForObject("SELECT credential_version FROM users WHERE id=?", Integer.class, id);
    return new Actor(id, credentialVersion);
  }

  private LetterService.Detail submit(Actor author, UUID workflow, String title, String body) {
    var draft = letters.create(author, title, body);
    return lifecycle.submit(author, draft.id(), workflow, draft.draftVersion());
  }
}
