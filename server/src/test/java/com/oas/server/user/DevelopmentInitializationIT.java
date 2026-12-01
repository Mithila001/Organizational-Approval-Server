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
        41,
        jdbc.queryForObject("SELECT count(*) FROM users JOIN live_accounts USING (id)", Integer.class));
    assertEquals(
        40,
        jdbc.queryForObject("SELECT count(*) FROM users WHERE principal_kind='ORDINARY'", Integer.class));
    assertEquals(
        4, jdbc.queryForObject("SELECT count(*) FROM organizational_units", Integer.class));
    assertEquals(
        7, jdbc.queryForObject("SELECT count(*) FROM roles WHERE role_key<>'SUPER_USER'", Integer.class));
    assertEquals(
        0,
        jdbc.queryForObject(
            "SELECT count(*) FROM users WHERE must_change_password", Integer.class));
    var encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    for (String hash : jdbc.queryForList("SELECT password_hash FROM users", String.class))
      assertTrue(encoder.matches(CURRENT, hash));
  }

  @Test
  void invalidReferencesAreRejectedBeforePasswordChangeOrOrganizationWrites() throws Exception {
    byte[] config =
        Files.readString(Path.of("config/dev-organization.example.json"))
            .replace("\"role\": \"CREATOR\"", "\"role\": \"MISSING\"")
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
