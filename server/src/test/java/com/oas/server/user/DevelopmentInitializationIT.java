package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.policy.PolicyMetadataService;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.profile.ProfileFieldService;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthenticationService;
import com.oas.server.workflow.WorkflowIntegrityValidator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class DevelopmentInitializationIT {
  @Container
  @SuppressWarnings("resource") // Testcontainers owns and closes this container.
  static final org.testcontainers.postgresql.PostgreSQLContainer DB =
      new org.testcontainers.postgresql.PostgreSQLContainer("postgres:18.4")
          .withDatabaseName("oas_dev")
          .withUsername("oas_dev");

  private static final String BOOTSTRAP = "Temporary-bootstrap-fixture";
  private static final String CURRENT = "Changed-protected-fixture";
  private JdbcTemplate jdbc;
  private MockEnvironment environment;
  private DevelopmentInitialization initialization;
  private UUID system;

  @BeforeEach
  void emptyOrganizationWithProtectedBootstrap() {
    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    var flyway = Flyway.configure().dataSource(source).cleanDisabled(false).load();
    flyway.clean();
    flyway.migrate();
    jdbc = new JdbcTemplate(source);
    var manager = new DataSourceTransactionManager(source);
    var guard = new AuthorizationGuard(jdbc);
    var accounts = new AccountAuthorityReader(jdbc);
    var reasons = new ReasonPolicyService(jdbc);
    var audit = new AuditWriter(jdbc);
    var integrity = new WorkflowIntegrityValidator(jdbc);
    environment =
        new MockEnvironment().withProperty("OAS_DEV_EMPLOYEE_PASSWORD", "Only-disposable-fixtures");
    environment.setActiveProfiles("dev");
    initialization =
        new DevelopmentInitialization(
            jdbc,
            guard,
            environment,
            new AuthenticationService(
                jdbc,
                null,
                null,
                new com.oas.server.workflow.WorkflowMembershipReader(jdbc),
                audit,
                manager),
            new SetupStatusService(jdbc, guard, accounts, reasons, audit),
            new IdentityConfigurationService(jdbc, guard, accounts, reasons, integrity, audit),
            new ProfileFieldService(jdbc, guard, accounts, reasons, audit),
            new PolicyMetadataService(jdbc, guard, accounts, reasons, audit),
            new AccountLifecycleService(
                jdbc, guard, accounts, reasons, integrity, audit, event -> {}),
            manager);
    system = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
        VALUES (?,'system','Protected fixture',?,'ACTIVE',true,'SUPER_USER')
        """,
        system,
        Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(BOOTSTRAP));
  }

  @Test
  void initializesThroughSharedServicesRetainsFirstLoginSafeguardsAndRetriesWithoutDuplicates()
      throws Exception {
    byte[] config = Files.readAllBytes(Path.of("config/dev-organization.example.json"));
    initialization.initialize(config, "system", BOOTSTRAP, CURRENT);
    assertEquals(
        "ACTIVE",
        jdbc.queryForObject("SELECT setup_state FROM organization_settings", String.class));
    assertEquals(
        5,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE principal_kind='ORDINARY' AND must_change_password",
            Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT credential_version FROM users WHERE id=?", Integer.class, system));
    assertFalse(
        jdbc.queryForObject(
            "SELECT must_change_password FROM users WHERE id=?", Boolean.class, system));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM profile_field_definitions WHERE lifecycle='ACTIVE'",
            Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM user_workflow_scopes WHERE mode='ALL_WORKFLOWS'", Integer.class));
    initialization.initialize(config, "system", BOOTSTRAP, CURRENT);
    assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
    assertEquals(
        1, jdbc.queryForObject("SELECT count(*) FROM development_initializations", Integer.class));
    byte[] changed =
        new String(config, StandardCharsets.UTF_8)
            .replace("Local Example Office", "Different office")
            .getBytes(StandardCharsets.UTF_8);
    assertThrows(
        IllegalArgumentException.class,
        () -> initialization.initialize(changed, "system", CURRENT, null));
    assertEquals(
        "Local Example Office",
        jdbc.queryForObject("SELECT organization_name FROM organization_settings", String.class));
  }

  @Test
  void mockRosterSharesReusableCredentialsAndCanBeSeededTwice() throws Exception {
    environment
        .withProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", "true")
        .withProperty("OAS_DEV_EMPLOYEE_PASSWORD", CURRENT);
    byte[] config = Files.readAllBytes(Path.of("config/dev-organization.seed.json"));
    initialization.initialize(config, "system", BOOTSTRAP, CURRENT);
    initialization.initialize(config, "system", BOOTSTRAP, CURRENT);
    assertEquals(
        32,
        jdbc.queryForObject(
            "SELECT count(*) FROM users JOIN live_accounts USING (id)", Integer.class));
    assertEquals(
        31,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE principal_kind='ORDINARY'", Integer.class));
    assertEquals(
        8, jdbc.queryForObject("SELECT count(*) FROM organizational_units", Integer.class));
    assertEquals(
        6,
        jdbc.queryForObject(
            "SELECT count(*) FROM roles WHERE role_key<>'super_user'", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE must_change_password", Integer.class));
    var encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    for (String hash : jdbc.queryForList("SELECT password_hash FROM users", String.class))
      assertTrue(encoder.matches(CURRENT, hash));
  }

  @Test
  void extendedCeylonAxisFixtureCreatesRealActivityAndIsRepeatable() throws Exception {
    environment
        .withProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", "true")
        .withProperty("OAS_DEV_INIT_ENABLED", "true")
        .withProperty("OAS_DEV_ACTIVITY_MODE", "Extended")
        .withProperty(
            "OAS_DEV_INIT_CONFIG",
            Path.of("config/dev-organization.seed.json").toAbsolutePath().toString())
        .withProperty("OAS_DEV_EMPLOYEE_PASSWORD", CURRENT);
    initialization.initialize(
        Files.readAllBytes(Path.of("config/dev-organization.seed.json")),
        "system",
        BOOTSTRAP,
        CURRENT);

    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    var manager = new DataSourceTransactionManager(source);
    var guard = new AuthorizationGuard(jdbc);
    var authority = new AccountAuthorityReader(jdbc);
    var reason = new ReasonPolicyService(jdbc);
    var audit = new AuditWriter(jdbc);
    var integrity = new WorkflowIntegrityValidator(jdbc);
    var definitions =
        new com.oas.server.workflow.definition.WorkflowDefinitions(
            jdbc, guard, authority, reason, audit);
    var execution = new com.oas.server.workflow.execution.GraphExecution(jdbc);
    var properties =
        new com.oas.server.common.FoundationProperties(
            null,
            null,
            new com.oas.server.common.FoundationProperties.Limits(1024, 4096, 10, 52428800),
            null,
            java.util.List.of());
    var letterService =
        new com.oas.server.letter.LetterService(
            jdbc,
            guard,
            org.mockito.Mockito.mock(com.oas.server.media.MediaFiles.class),
            properties,
            manager);
    var graphActions =
        new com.oas.server.orchestration.GraphLetterActions(
            jdbc, guard, authority, reason, letterService, execution, audit);
    var identities =
        new IdentityConfigurationService(jdbc, guard, authority, reason, integrity, audit);
    var accounts =
        new AccountLifecycleService(jdbc, guard, authority, reason, integrity, audit, event -> {});
    var delivery =
        new com.oas.server.workflow.execution.GraphDelivery(
            jdbc, guard, execution, authority, manager);
    var seed =
        new CeylonAxisSeed(
            environment,
            jdbc,
            guard,
            manager,
            definitions,
            graphActions,
            letterService,
            accounts,
            delivery,
            new com.oas.server.workspace.WorkspaceReader(jdbc, guard, letterService));
    seed.run(null);
    seed.run(null);
    assertEquals(
        3,
        jdbc.queryForObject(
            "SELECT fixture_stage FROM development_initializations", Integer.class));
    assertTrue(
        jdbc.queryForObject(
            "SELECT fixture_extended FROM development_initializations", Boolean.class));
    assertEquals(
        31,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE principal_kind='ORDINARY'", Integer.class));
    assertEquals(7, jdbc.queryForObject("SELECT count(*) FROM workflows", Integer.class));
    assertEquals(
        7,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_versions WHERE lifecycle='PUBLISHED'", Integer.class));
    assertEquals(
        100,
        jdbc.queryForObject(
            """
        SELECT count(*) FROM workflow_checkpoints c JOIN workflow_versions v ON v.id=c.version_id
        JOIN workflows w ON w.id=v.workflow_id WHERE w.name='Major Project Authorization'
        """,
            Integer.class));
    assertEquals(
        60,
        jdbc.queryForObject(
            "SELECT count(*) FROM letters WHERE source_relationship IS NULL", Integer.class));
    assertEquals(
        2,
        jdbc.queryForObject(
            "SELECT count(*) FROM letters WHERE source_relationship='RESUBMISSION'",
            Integer.class));
    assertEquals(
        2,
        jdbc.queryForObject(
            """
            SELECT count(*) FROM letters l JOIN letter_revisions r ON r.id=l.current_revision_id
            WHERE l.source_relationship='RESUBMISSION' AND r.title IN (?,?)
            """,
            Integer.class,
            "Office meeting refreshments claim – itemized receipt supplied",
            "Alternative fire-door specification – compliance evidence supplied"));
    assertEquals(
        6,
        jdbc.queryForObject(
            "SELECT count(*) FROM letters WHERE source_relationship='DERIVED'", Integer.class));
    assertEquals(
        27,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_personal_acknowledgements WHERE acknowledged_at IS NULL",
            Integer.class));
    assertEquals(
        27,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_personal_acknowledgements WHERE acknowledged_at IS NOT NULL",
            Integer.class));
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM media_files", Integer.class));
    assertEquals(68, jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class));
    assertEquals(
        8, jdbc.queryForObject("SELECT count(*) FROM organizational_units", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE principal_kind='ORDINARY' AND must_change_password",
            Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username='riyasa' AND account_status='SUSPENDED'",
            Integer.class));

    // A staffing-only HR actor may change published staffing, but cannot modify a draft.
    var tx = new org.springframework.transaction.support.TransactionTemplate(manager);
    UUID hr = jdbc.queryForObject("SELECT id FROM users WHERE username='dilinif'", UUID.class);
    UUID ordinary = jdbc.queryForObject("SELECT id FROM users WHERE username='imrann'", UUID.class);
    UUID workflow =
        jdbc.queryForObject(
            "SELECT id FROM workflows WHERE name='Staff Expense Reimbursement'", UUID.class);
    UUID published =
        jdbc.queryForObject(
            "SELECT current_version_id FROM workflows WHERE id=?", UUID.class, workflow);
    UUID checkpoint =
        jdbc.queryForObject(
            "SELECT id FROM workflow_checkpoints WHERE version_id=? AND client_key='review'",
            UUID.class,
            published);
    UUID reviewer =
        jdbc.queryForObject("SELECT id FROM users WHERE username='mohameda'", UUID.class);
    long publishedVersion =
        jdbc.queryForObject(
            "SELECT version FROM workflow_versions WHERE id=?", Long.class, published);
    tx.execute(
        s ->
            definitions.replaceStaffing(
                hr,
                java.util.List.of(
                    new com.oas.server.workflow.definition.WorkflowDefinitions.StaffingTarget(
                        workflow,
                        published,
                        checkpoint,
                        publishedVersion,
                        java.util.Set.of(reviewer))),
                "Verify published staffing authority"));
    UUID draft = tx.execute(s -> definitions.createDraft(hr, workflow, published, null));
    UUID draftCheckpoint =
        jdbc.queryForObject(
            "SELECT id FROM workflow_checkpoints WHERE version_id=? AND client_key='review'",
            UUID.class,
            draft);
    long draftVersion =
        jdbc.queryForObject("SELECT version FROM workflow_versions WHERE id=?", Long.class, draft);
    var denied =
        assertThrows(
            com.oas.server.common.ContractProblem.class,
            () ->
                tx.execute(
                    s ->
                        definitions.replaceStaffing(
                            ordinary,
                            java.util.List.of(
                                new com.oas.server.workflow.definition.WorkflowDefinitions
                                    .StaffingTarget(
                                    workflow,
                                    draft,
                                    draftCheckpoint,
                                    draftVersion,
                                    java.util.Set.of(reviewer))),
                            "Attempt draft staffing")));
    assertEquals("FORBIDDEN", denied.code());
    tx.execute(
        s ->
            definitions.replaceStaffing(
                hr,
                java.util.List.of(
                    new com.oas.server.workflow.definition.WorkflowDefinitions.StaffingTarget(
                        workflow,
                        draft,
                        draftCheckpoint,
                        draftVersion,
                        java.util.Set.of(reviewer))),
                "Configure draft workflow staffing"));
  }

  @Test
  void configuredCeylonFixturePublishesCurrentVersionsWithoutLetters() throws Exception {
    environment
        .withProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", "true")
        .withProperty("OAS_DEV_INIT_ENABLED", "true")
        .withProperty("OAS_DEV_ACTIVITY_MODE", "Configured")
        .withProperty(
            "OAS_DEV_INIT_CONFIG",
            Path.of("config/dev-organization.seed.json").toAbsolutePath().toString())
        .withProperty("OAS_DEV_EMPLOYEE_PASSWORD", CURRENT);
    initialization.initialize(
        Files.readAllBytes(Path.of("config/dev-organization.seed.json")),
        "system",
        BOOTSTRAP,
        CURRENT);

    var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
    var manager = new DataSourceTransactionManager(source);
    var guard = new AuthorizationGuard(jdbc);
    var authority = new AccountAuthorityReader(jdbc);
    var reason = new ReasonPolicyService(jdbc);
    var audit = new AuditWriter(jdbc);
    var integrity = new WorkflowIntegrityValidator(jdbc);
    var definitions =
        new com.oas.server.workflow.definition.WorkflowDefinitions(
            jdbc, guard, authority, reason, audit);
    var execution = new com.oas.server.workflow.execution.GraphExecution(jdbc);
    var properties =
        new com.oas.server.common.FoundationProperties(
            null,
            null,
            new com.oas.server.common.FoundationProperties.Limits(1024, 4096, 10, 52428800),
            null,
            java.util.List.of());
    var letterService =
        new com.oas.server.letter.LetterService(
            jdbc,
            guard,
            org.mockito.Mockito.mock(com.oas.server.media.MediaFiles.class),
            properties,
            manager);
    var graphActions =
        new com.oas.server.orchestration.GraphLetterActions(
            jdbc, guard, authority, reason, letterService, execution, audit);
    var accounts =
        new AccountLifecycleService(jdbc, guard, authority, reason, integrity, audit, event -> {});
    var delivery =
        new com.oas.server.workflow.execution.GraphDelivery(
            jdbc, guard, execution, authority, manager);
    var seed =
        new CeylonAxisSeed(
            environment,
            jdbc,
            guard,
            manager,
            definitions,
            graphActions,
            letterService,
            accounts,
            delivery,
            new com.oas.server.workspace.WorkspaceReader(jdbc, guard, letterService));
    seed.run(null);

    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT fixture_stage FROM development_initializations", Integer.class));
    assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM workflows", Integer.class));
    assertEquals(
        7,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflow_versions WHERE lifecycle='PUBLISHED'", Integer.class));
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM letters", Integer.class));
    assertEquals(
        30,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE default_workflow_id IS NOT NULL", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE username='dilinif' AND default_workflow_id IS NOT NULL",
            Integer.class));
    assertEquals(
        1,
        jdbc.queryForObject(
            "SELECT count(*) FROM workflows w JOIN workflow_versions v ON v.id=w.current_version_id WHERE w.name=? AND v.version_number=2",
            Integer.class,
            "Orion Project – Engineering Variation"));
  }

  @Test
  void invalidReferencesAreRejectedBeforePasswordChangeOrOrganizationWrites() throws Exception {
    byte[] config =
        Files.readString(Path.of("config/dev-organization.example.json"))
            .replace("\"role\": \"creator\"", "\"role\": \"MISSING\"")
            .getBytes(StandardCharsets.UTF_8);
    assertThrows(
        IllegalArgumentException.class,
        () -> initialization.initialize(config, "system", BOOTSTRAP, CURRENT));
    assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT credential_version FROM users WHERE id=?", Integer.class, system));
    assertTrue(
        jdbc.queryForObject(
            "SELECT must_change_password FROM users WHERE id=?", Boolean.class, system));
    assertEquals(
        "INITIALIZING",
        jdbc.queryForObject("SELECT setup_state FROM organization_settings", String.class));
  }
}
