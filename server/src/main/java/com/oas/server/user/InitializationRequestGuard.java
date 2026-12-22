package com.oas.server.user;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Validates explicit initialization before the protected bootstrap runner can write an identity.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 90)
public class InitializationRequestGuard implements ApplicationRunner {
  public static final String BASIC = "Demo-CeylonAxisEngineering-Basic";
  public static final String FULL = "Demo-CeylonAxisEngineering-Full";

  private final Environment environment;
  private final JdbcTemplate jdbc;

  public InitializationRequestGuard(Environment environment, JdbcTemplate jdbc) {
    this.environment = environment;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    String mode = environment.getProperty("OAS_ONESHOT", "");
    String scenario = environment.getProperty("OAS_POPULATION_SCENARIO", "");
    if (mode.isBlank() && scenario.isBlank()) return;
    boolean population = mode.equals("populate");
    if ((!Set.of("initialize", "restore-validate", "reset-application-data").contains(mode)
            && !population)
        || (population && !Set.of(BASIC, FULL).contains(scenario))
        || (!population && !scenario.isBlank()))
      throw new IllegalStateException("Invalid one-shot initialization or population request");

    String expected = runtimeRole(environment);
    if (population && expected.equals("oas_prod"))
      throw new IllegalStateException("Population requires a dev or demo runtime");
    if (!mode.equals("initialize")
        && environment.getProperty("OAS_BOOTSTRAP_ENABLED", Boolean.class, false))
      throw new IllegalStateException(
          "Run core initialization separately from maintenance or population");
    String database =
        mode.equals("restore-validate") ? stagingDatabase(environment, expected) : expected;
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT current_database()=? AND current_user=?", Boolean.class, database, expected)))
      throw new IllegalStateException("One-shot operation requires the matching database and role");
    if (!population) return;
    if (expected.equals("oas_demo")
        && !environment.getProperty("OAS_DEMO_LOCAL_HTTP", Boolean.class, false))
      throw new IllegalStateException(
          "Demo fixtures require the isolated loopback demo configuration");
    requireCore(jdbc);

    Path config = Path.of(required("OAS_DEV_INIT_CONFIG")).toAbsolutePath().normalize();
    if (!Files.isRegularFile(config, LinkOption.NOFOLLOW_LINKS) || Files.size(config) > 262144)
      throw new IllegalArgumentException("Invalid initialization config");
    byte[] input;
    try (var stream = Files.newInputStream(config, LinkOption.NOFOLLOW_LINKS)) {
      input = stream.readNBytes(262145);
    }
    if (input.length > 262144)
      throw new IllegalArgumentException("Initialization config exceeds limit");
    var parsed = DevelopmentInitialization.parse(input);
    if (!Boolean.TRUE.equals(parsed.organization().demoDesignation())
        || !"Ceylon Axis Engineering (Pvt) Ltd".equals(parsed.organization().name())
        || parsed.employees().size() != 31)
      throw new IllegalStateException("Population requires the Ceylon Axis demo fixture");
    required("OAS_DEV_SUPER_USER_USERNAME");
    required("OAS_DEV_SUPER_USER_PASSWORD");
    String fixturePassword = required("OAS_DEV_EMPLOYEE_PASSWORD");
    if (fixturePassword.length() < 12
        || fixturePassword.length() > 128
        || !fixturePassword.equals(required("OAS_DEV_SUPER_USER_NEW_PASSWORD")))
      throw new IllegalStateException("Ceylon Axis requires a valid shared fixture password");
    if (scenario.equals(FULL)) {
      for (String name : Set.of("dev-workflows.seed.json", "dev-activity.seed.json")) {
        Path sibling = config.resolveSibling(name);
        if (!Files.isRegularFile(sibling, LinkOption.NOFOLLOW_LINKS)
            || Files.size(sibling) > 262144)
          throw new IllegalArgumentException("Invalid Full fixture file");
      }
    }
  }

  public static String runtimeRole(Environment environment) {
    var profiles =
        Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    if (profiles.size() != 1)
      throw new IllegalStateException("Select a single OAS runtime profile");
    return "oas_" + profiles.getFirst();
  }

  public static String stagingDatabase(Environment environment, String role) {
    String stage = environment.getRequiredProperty("OAS_MAINTENANCE_DB");
    if (!stage.matches(role + "_stage_[a-f0-9]{12}"))
      throw new IllegalStateException("Restore validation requires the isolated staging database");
    return stage;
  }

  public static void requireCore(JdbcTemplate jdbc) {
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS (SELECT 1 FROM users WHERE principal_kind='SUPER_USER' AND account_status='ACTIVE')
          AND EXISTS (SELECT 1 FROM permissions)
          AND EXISTS (SELECT 1 FROM organization_settings WHERE id=1)
          AND EXISTS (SELECT 1 FROM acknowledgement_policy WHERE id=1)
        """,
            Boolean.class))) throw new IllegalStateException("Core initialization is incomplete");
  }

  private String required(String name) {
    String value = environment.getProperty(name);
    if (value == null || value.isBlank()) throw new IllegalStateException(name + " is required");
    return value;
  }
}
