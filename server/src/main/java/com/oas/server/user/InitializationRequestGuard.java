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

/** Validates explicit initialization before the protected bootstrap runner can write an identity. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 90)
public class InitializationRequestGuard implements ApplicationRunner {
  private final Environment environment;
  private final JdbcTemplate jdbc;

  public InitializationRequestGuard(Environment environment, JdbcTemplate jdbc) {
    this.environment = environment;
    this.jdbc = jdbc;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    boolean initialize = environment.getProperty("OAS_DEV_INIT_ENABLED", Boolean.class, false);
    String activity = environment.getProperty("OAS_DEV_ACTIVITY_MODE", "");
    if (!initialize && activity.isBlank()) return;

    var profiles =
        Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    if (profiles.size() != 1 || profiles.contains("prod"))
      throw new IllegalStateException("Explicit initialization requires one dev or demo profile");
    boolean demo = profiles.contains("demo");
    if (!initialize
        || (demo
            && (!activity.equals("Full")
                || !environment.getProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", Boolean.class, false)))
        || (!activity.isBlank()
            && !Set.of("Organization", "Configured", "Full", "Extended").contains(activity)))
      throw new IllegalStateException("Invalid explicit initialization request for this profile");

    String expected = demo ? "oas_demo" : "oas_dev";
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT current_database()=? AND current_user=?", Boolean.class, expected, expected)))
      throw new IllegalStateException("Initialization requires the matching isolated database and role");

    Path config = Path.of(required("OAS_DEV_INIT_CONFIG")).toAbsolutePath().normalize();
    if (!Files.isRegularFile(config, LinkOption.NOFOLLOW_LINKS) || Files.size(config) > 262144)
      throw new IllegalArgumentException("Invalid initialization config");
    byte[] input;
    try (var stream = Files.newInputStream(config, LinkOption.NOFOLLOW_LINKS)) {
      input = stream.readNBytes(262145);
    }
    if (input.length > 262144) throw new IllegalArgumentException("Initialization config exceeds limit");
    var parsed = DevelopmentInitialization.parse(input);
    if (demo
        && (!Boolean.TRUE.equals(parsed.organization().demoDesignation())
            || !"Ceylon Axis Engineering (Pvt) Ltd".equals(parsed.organization().name())
            || parsed.employees().size() != 31))
      throw new IllegalStateException("Demo initialization requires the matching Ceylon Axis fixture");
    String seedUsername = required("OAS_DEV_SUPER_USER_USERNAME");
    String seedPassword = required("OAS_DEV_SUPER_USER_PASSWORD");
    if (seedPassword.length() < 12 || seedPassword.length() > 128)
      throw new IllegalStateException("Protected initialization password must have 12 to 128 characters");
    if (demo) {
      String fixturePassword = required("OAS_DEV_EMPLOYEE_PASSWORD");
      if (fixturePassword.length() < 12 || fixturePassword.length() > 128)
        throw new IllegalStateException("Demo fixture password must have 12 to 128 characters");
      for (String name :
          Set.of("dev-workflows.seed.json", "dev-activity.seed.json")) {
        Path sibling = config.resolveSibling(name);
        if (!Files.isRegularFile(sibling, LinkOption.NOFOLLOW_LINKS) || Files.size(sibling) > 262144)
          throw new IllegalArgumentException("Invalid demo fixture file");
      }
    }
    if (Boolean.parseBoolean(environment.getProperty("OAS_BOOTSTRAP_ENABLED", "false"))) {
      if (!seedUsername.equals(required("OAS_BOOTSTRAP_USERNAME")))
        throw new IllegalStateException("Bootstrap and initialization identities must match");
      String bootstrapPassword = required("OAS_BOOTSTRAP_PASSWORD");
      if (bootstrapPassword.length() < 12
          || bootstrapPassword.length() > 128
          || (demo && bootstrapPassword.equals(required("OAS_DEV_EMPLOYEE_PASSWORD"))))
        throw new IllegalStateException("Invalid temporary bootstrap credential");
    }
  }

  private String required(String name) {
    String value = environment.getProperty(name);
    if (value == null || value.isBlank()) throw new IllegalStateException(name + " is required");
    return value;
  }
}
