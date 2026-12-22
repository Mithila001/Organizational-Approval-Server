package com.oas.server.user;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.policy.PolicyMetadataService;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.profile.ProfileFieldService;
import com.oas.server.security.AdministrativeScope;
import com.oas.server.security.AuthenticationService;
import com.oas.server.security.AuthorizationPolicy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Bounded JSON adapter around the normal setup/provisioning services; no alternate SQL wizard. */
@Service
@Profile("dev | demo")
public class DevelopmentInitialization {
  public record Organization(String name, Boolean demoDesignation) {}

  public record Unit(String key, String name) {}

  public record Target(IdentityConfigurationService.Slot operation, String role) {}

  public record Role(
      String key,
      String name,
      Set<String> capabilities,
      List<Target> targets,
      Set<String> delegableCapabilities) {}

  public record Field(
      String key,
      String label,
      String helpText,
      ProfileFieldService.Type type,
      boolean required,
      boolean allRoles,
      Set<String> roles,
      boolean employeeVisible,
      boolean employeeEditable,
      int displayOrder,
      BigDecimal minimum,
      BigDecimal maximum,
      List<ProfileFieldService.Option> options) {}

  public record Employee(
      String username,
      String displayName,
      String role,
      String unit,
      String passwordEnvironment,
      Map<String, Object> profileValues,
      AdministrativeScope.UnitMode unitScope,
      Set<String> selectedUnits,
      AdministrativeScope.WorkflowMode workflowScope) {}

  public record Configuration(
      int schemaVersion,
      Long expectedSetupVersion,
      Organization organization,
      List<Unit> units,
      List<Role> roles,
      List<Field> profileFields,
      Map<String, ReasonPolicyService.Mode> reasonPolicies,
      List<Employee> employees,
      String reason) {}

  private record Identity(UUID id, String hash, boolean mustChange, int credential) {}

  private static final JsonMapper JSON =
      JsonMapper.builder()
          .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
          .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
          .enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .build();
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final Environment environment;
  private final AuthenticationService authentication;
  private final SetupStatusService setup;
  private final IdentityConfigurationService identities;
  private final ProfileFieldService fields;
  private final PolicyMetadataService policies;
  private final AccountLifecycleService accounts;
  private final TransactionTemplate tx;
  private final Argon2PasswordEncoder passwords =
      Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

  public DevelopmentInitialization(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      Environment environment,
      AuthenticationService authentication,
      SetupStatusService setup,
      IdentityConfigurationService identities,
      ProfileFieldService fields,
      PolicyMetadataService policies,
      AccountLifecycleService accounts,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.environment = environment;
    this.authentication = authentication;
    this.setup = setup;
    this.identities = identities;
    this.fields = fields;
    this.policies = policies;
    this.accounts = accounts;
    this.tx = new TransactionTemplate(manager);
    this.tx.setTimeout(180);
  }

  public void initialize(
      byte[] input, String username, String currentPassword, String newPassword) {
    var profiles =
        java.util.Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    if (profiles.size() != 1 || profiles.contains("prod"))
      throw invalid("Development profile required");
    String expectedDatabase = profiles.contains("demo") ? "oas_demo" : "oas_dev";
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT current_database()=? AND current_user=?",
            Boolean.class,
            expectedDatabase,
            expectedDatabase)))
      throw invalid("Initialization requires the matching isolated database and role");
    boolean sharedFixtureLogin = !environment.getProperty("OAS_POPULATION_SCENARIO", "").isBlank();
    Configuration config = parse(input);
    if (profiles.contains("demo")
        && (!Boolean.TRUE.equals(config.organization().demoDesignation())
            || !"Ceylon Axis Engineering (Pvt) Ltd".equals(config.organization().name())
            || config.employees().size() != 31))
      throw invalid("Demo initialization requires the matching Ceylon Axis demo fixture");
    Map<String, String> fixturePasswords = validate(config);
    String fingerprint = fingerprint(JSON.writeValueAsString(config));
    tx.executeWithoutResult(
        ignored -> {
          guard.acquire(true);
          Identity actor = identity(username);
          String provided = currentPassword;
          if (!passwords.matches(provided, actor.hash())) {
            // A matching completed fixture may already have changed the bootstrap credential.
            if (newPassword == null || !passwords.matches(newPassword, actor.hash()))
              throw new SecurityException("Development Super User authentication failed");
            provided = newPassword;
          }
          if (actor.mustChange()) {
            if (newPassword == null || newPassword.equals(provided))
              throw invalid("A distinct fixture password is required for initial password change");
            authentication.changePassword(actor.id(), provided, newPassword);
            actor = identity(username);
          }
          apply(actor, config, fixturePasswords, fingerprint, sharedFixtureLogin);
        });
  }

  static Configuration parse(byte[] input) {
    if (input == null || input.length == 0 || input.length > 262144)
      throw invalid("Invalid initialization config");
    try {
      Configuration config = JSON.readValue(input, Configuration.class);
      if (config == null || config.schemaVersion() != 1)
        throw invalid("Unsupported initialization schema");
      return config;
    } catch (RuntimeException malformed) {
      // Jackson errors may quote arbitrary config contents; do not include their message/cause.
      throw invalid("Invalid initialization JSON or unsupported schema");
    }
  }

  private void apply(
      Identity actor,
      Configuration config,
      Map<String, String> fixturePasswords,
      String hash,
      boolean sharedFixtureLogin) {
    guard.acquire(true);
    Identity current =
        jdbc.queryForObject(
            "SELECT id,password_hash,must_change_password,credential_version FROM users WHERE id=? AND principal_kind='SUPER_USER' AND account_status='ACTIVE'",
            (rs, n) ->
                new Identity(
                    rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getInt(4)),
            actor.id());
    if (current.credential() != actor.credential() || current.mustChange())
      throw new SecurityException("Development identity changed");
    var previous =
        jdbc.queryForList(
            "SELECT config_hash FROM development_initializations WHERE id=1", String.class);
    var status = setup.status(actor.id(), actor.credential());
    if (!previous.isEmpty()) {
      if (previous.getFirst().equals(hash) && status.state().equals("ACTIVE")) return;
      throw invalid(
          "Initialization input differs from the completed configuration; use ordinary administration");
    }
    if (!status.state().equals("INITIALIZING") || status.version() != config.expectedSetupVersion())
      throw invalid("Initialization requires the expected open setup version");
    if (jdbc.queryForObject(
            "SELECT (SELECT count(*) FROM organizational_units)+(SELECT count(*) FROM roles WHERE role_key<>'super_user')",
            Long.class)
        != 0)
      throw invalid("Initialize an empty organization or finish existing setup through its APIs");
    Map<String, UUID> units = new HashMap<>(), roles = new HashMap<>(), fieldIds = new HashMap<>();
    var currentPolicies =
        new HashMap<>(policies.policies(actor.id(), actor.credential()).operations());
    setup.organization(
        actor.id(),
        actor.credential(),
        status.version(),
        config.organization().name(),
        config.organization().demoDesignation());
    for (Unit unit : config.units())
      units.put(unit.key(), identities.createUnit(actor.id(), unit.name()).id());
    for (Role role : config.roles())
      roles.put(role.key(), identities.createRole(actor.id(), role.key(), role.name()).id());
    for (Role role : config.roles()) {
      UUID id = roles.get(role.key());
      identities.changeRolePermissions(
          actor.id(),
          id,
          0,
          role.capabilities(),
          reason(currentPolicies, "system.role.permissions", config.reason()));
      var targets = new ArrayList<IdentityConfigurationService.TargetRule>();
      for (Target target : role.targets())
        targets.add(
            new IdentityConfigurationService.TargetRule(
                target.operation(),
                roles.get(target.role()),
                AccountLifecycleService.Effect.ALLOW));
      var permissions =
          role.delegableCapabilities().stream()
              .map(
                  key ->
                      new IdentityConfigurationService.PermissionRule(
                          key, AccountLifecycleService.Effect.ALLOW))
              .toList();
      identities.delegation(
          actor.id(),
          id,
          false,
          1,
          targets,
          permissions,
          reason(currentPolicies, "system.delegation.update", config.reason()));
    }
    for (Field field : config.profileFields()) {
      var definition =
          new ProfileFieldService.Definition(
              field.key(),
              field.label(),
              field.helpText(),
              field.type(),
              field.required(),
              field.allRoles(),
              field.roles().stream().map(roles::get).collect(java.util.stream.Collectors.toSet()),
              field.employeeVisible(),
              field.employeeEditable(),
              field.displayOrder(),
              field.minimum(),
              field.maximum(),
              field.options());
      var created =
          fields.create(
              actor.id(),
              actor.credential(),
              definition,
              reason(currentPolicies, "system.profile_field.update", config.reason()));
      fields.transition(
          actor.id(),
          actor.credential(),
          created.id(),
          created.version(),
          "ACTIVE",
          reason(currentPolicies, "system.profile_field.update", config.reason()));
      fieldIds.put(field.key(), created.id());
    }
    if (!config.reasonPolicies().isEmpty()) {
      var next = new HashMap<>(currentPolicies);
      next.putAll(config.reasonPolicies());
      policies.update(
          actor.id(),
          actor.credential(),
          status.policyRevision(),
          next,
          reason(currentPolicies, "system.policy.update", config.reason()));
      currentPolicies = next;
    }
    setup.finalizeSetup(
        actor.id(),
        actor.credential(),
        setup.status(actor.id(), actor.credential()).version(),
        reason(currentPolicies, "system.setup.finalize", config.reason()));
    for (Employee employee : config.employees()) {
      Map<UUID, Object> values = new HashMap<>();
      employee.profileValues().forEach((key, value) -> values.put(fieldIds.get(key), value));
      String password = fixturePasswords.get(employee.passwordEnvironment());
      var created =
          accounts.provision(
              actor.id(),
              employee.username(),
              employee.displayName(),
              roles.get(employee.role()),
              units.get(employee.unit()),
              password,
              values);
      if (employee.unitScope() != AdministrativeScope.UnitMode.OWN_UNIT
          || employee.workflowScope() != AdministrativeScope.WorkflowMode.SELECTED_WORKFLOWS) {
        identities.scope(
            actor.id(),
            created.id(),
            created.version(),
            new AdministrativeScope(
                employee.unitScope(),
                employee.selectedUnits().stream()
                    .map(units::get)
                    .collect(java.util.stream.Collectors.toSet()),
                employee.workflowScope(),
                Set.of()),
            reason(currentPolicies, "system.scope.update", config.reason()));
      }
      if (sharedFixtureLogin) authentication.changePassword(created.id(), password, password);
    }
    jdbc.update("INSERT INTO development_initializations(id,config_hash) VALUES (1,?)", hash);
  }

  private Map<String, String> validate(Configuration config) {
    if (config.expectedSetupVersion() == null
        || config.expectedSetupVersion() < 0
        || config.organization() == null
        || config.organization().demoDesignation() == null)
      throw invalid("Invalid organization setup metadata");
    text(config.organization().name(), 250);
    bounded(config.units(), 1, 100);
    bounded(config.roles(), 1, 100);
    bounded(config.profileFields(), 0, 100);
    bounded(config.employees(), 0, 100);
    if (config.reasonPolicies() == null
        || !ReasonPolicyService.defaults().keySet().containsAll(config.reasonPolicies().keySet())
        || config.reasonPolicies().containsValue(null)) throw invalid("Unknown reason policy");
    text(config.reason(), 1000);
    Set<String> unitKeys = new HashSet<>(),
        roleKeys = new HashSet<>(),
        fieldKeys = new HashSet<>(),
        usernames = new HashSet<>();
    Set<String> unitNames = new HashSet<>();
    for (Unit unit : config.units()) {
      key(unit.key());
      text(unit.name(), 250);
      if (!unitKeys.add(unit.key()) || !unitNames.add(unit.name().strip().toLowerCase(Locale.ROOT)))
        throw invalid("Duplicate unit");
    }
    for (Role role : config.roles()) {
      if (role.key() == null
          || !role.key().matches("[a-z][a-z0-9_]{0,99}")
          || role.key().equals("super_user")
          || !roleKeys.add(role.key())) throw invalid("Invalid or duplicate role");
      text(role.name(), 250);
      bounded(role.capabilities(), 0, 100);
      bounded(role.targets(), 0, 500);
      bounded(role.delegableCapabilities(), 0, 100);
      AuthorizationPolicy.validateCapabilities(role.capabilities());
    }
    Set<String> capabilities =
        new HashSet<>(
            jdbc.queryForList(
                "SELECT permission_key FROM permissions WHERE ordinary_capability", String.class));
    Set<String> delegable =
        new HashSet<>(
            jdbc.queryForList(
                "SELECT permission_key FROM permissions WHERE ordinary_capability AND permission_key LIKE 'letter.%'",
                String.class));
    for (Role role : config.roles()) {
      if (!capabilities.containsAll(role.capabilities())
          || !delegable.containsAll(role.delegableCapabilities()))
        throw invalid("Unknown or protected capability");
      Set<Target> seen = new HashSet<>();
      for (Target target : role.targets())
        if (target == null
            || target.operation() == null
            || !roleKeys.contains(target.role())
            || !seen.add(target)) throw invalid("Invalid delegation target");
    }
    for (Field field : config.profileFields()) {
      key(field.key());
      text(field.label(), 250);
      bounded(field.roles(), 0, 100);
      bounded(field.options(), 0, 100);
      if (!fieldKeys.add(field.key())
          || field.type() == null
          || !roleKeys.containsAll(field.roles())
          || (field.allRoles() && !field.roles().isEmpty())
          || (!field.allRoles() && field.roles().isEmpty()))
        throw invalid("Invalid profile configuration reference");
    }
    Map<String, String> passwords = new HashMap<>();
    for (Employee employee : config.employees()) {
      text(employee.username(), 128);
      text(employee.displayName(), 250);
      if (!usernames.add(UsernameRules.canonical(employee.username()))
          || !roleKeys.contains(employee.role())
          || !unitKeys.contains(employee.unit())
          || employee.passwordEnvironment() == null
          || !employee.passwordEnvironment().matches("OAS_DEV_[A-Z0-9_]{1,100}")
          || employee.profileValues() == null
          || !fieldKeys.containsAll(employee.profileValues().keySet())
          || employee.unitScope() == null
          || employee.workflowScope() == null
          || employee.selectedUnits() == null
          || !unitKeys.containsAll(employee.selectedUnits())
          || employee.unitScope() != AdministrativeScope.UnitMode.OWN_AND_SELECTED
              && !employee.selectedUnits().isEmpty())
        throw invalid("Invalid employee fixture reference");
      String password = environment.getProperty(employee.passwordEnvironment());
      if (password == null || password.length() < 12 || password.length() > 128)
        throw invalid("Fixture password environment is missing or invalid");
      passwords.put(employee.passwordEnvironment(), password);
    }
    return passwords;
  }

  private Identity identity(String username) {
    if (username == null) throw invalid("Development identity is required");
    var identities =
        jdbc.query(
            "SELECT id,password_hash,must_change_password,credential_version FROM users WHERE username=? AND principal_kind='SUPER_USER' AND account_status='ACTIVE'",
            (rs, n) ->
                new Identity(
                    rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getInt(4)),
            username.strip().toLowerCase(Locale.ROOT));
    if (identities.size() != 1)
      throw new SecurityException("Protected development identity unavailable");
    return identities.getFirst();
  }

  private static String reason(
      Map<String, ReasonPolicyService.Mode> policies, String operation, String reason) {
    return policies.get(operation) == ReasonPolicyService.Mode.OFF ? null : reason;
  }

  private static void bounded(java.util.Collection<?> values, int minimum, int maximum) {
    if (values == null
        || values.size() < minimum
        || values.size() > maximum
        || values.stream().anyMatch(java.util.Objects::isNull))
      throw invalid("Invalid initialization collection");
  }

  private static void key(String value) {
    if (value == null || !value.matches("[a-z][a-z0-9_]{0,63}"))
      throw invalid("Invalid stable configuration key");
  }

  private static void text(String value, int maximum) {
    if (value == null || value.isBlank() || value.length() > maximum || value.indexOf(0) >= 0)
      throw invalid("Invalid initialization text");
  }

  private static String fingerprint(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  private static IllegalArgumentException invalid(String detail) {
    return new IllegalArgumentException(detail);
  }
}
