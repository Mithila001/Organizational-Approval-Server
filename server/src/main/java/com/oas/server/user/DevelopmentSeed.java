package com.oas.server.user;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile("dev | demo")
@Order(200)
public class DevelopmentSeed implements ApplicationRunner {
  private final Environment environment;
  private final DevelopmentInitialization initialization;

  public DevelopmentSeed(Environment environment, DevelopmentInitialization initialization) {
    this.environment = environment;
    this.initialization = initialization;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    if (!Boolean.parseBoolean(environment.getProperty("OAS_DEV_INIT_ENABLED", "false"))) return;
    var profiles =
        Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    if (profiles.size() != 1 || profiles.contains("prod"))
      throw new IllegalStateException(
          "Development initialization requires exactly one dev/demo profile");
    if (profiles.contains("demo")
        && (!"Full".equals(environment.getProperty("OAS_DEV_ACTIVITY_MODE"))
            || !environment.getProperty("OAS_DEV_SHARED_FIXTURE_LOGIN", Boolean.class, false)))
      throw new IllegalStateException("Demo initialization requires the explicit Full fixture");
    Path config = Path.of(required("OAS_DEV_INIT_CONFIG")).toAbsolutePath().normalize();
    if (!Files.isRegularFile(config, LinkOption.NOFOLLOW_LINKS) || Files.size(config) > 262144)
      throw new IllegalArgumentException("Invalid initialization config");
    byte[] input;
    try (var stream = Files.newInputStream(config, LinkOption.NOFOLLOW_LINKS)) {
      input = stream.readNBytes(262145);
    }
    if (input.length > 262144)
      throw new IllegalArgumentException("Initialization config exceeds limit");
    initialization.initialize(
        input,
        required("OAS_DEV_SUPER_USER_USERNAME"),
        required("OAS_DEV_SUPER_USER_PASSWORD"),
        environment.getProperty("OAS_DEV_SUPER_USER_NEW_PASSWORD"));
    org.slf4j.LoggerFactory.getLogger(getClass())
        .info("Explicit development initialization completed");
  }

  private String required(String key) {
    String value = environment.getProperty(key);
    if (value == null || value.isBlank()) throw new IllegalStateException(key + " is required");
    return value;
  }
}
