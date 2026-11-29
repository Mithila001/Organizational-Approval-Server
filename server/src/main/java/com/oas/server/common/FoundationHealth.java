package com.oas.server.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sql.DataSource;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component("foundation")
public class FoundationHealth implements HealthIndicator {
  private final DataSource dataSource;
  private final FoundationProperties properties;
  private final ScannerConnection scanner;

  public FoundationHealth(
      DataSource dataSource,
      Environment env,
      FoundationProperties properties,
      ScannerConnection scanner)
      throws IOException {
    this.dataSource = dataSource;
    this.properties = properties;
    this.scanner = scanner;
    boolean dev = env.matchesProfiles("dev"),
        demo = env.matchesProfiles("demo"),
        prod = env.matchesProfiles("prod");
    if (properties.jwt().enabled())
      throw new IllegalStateException("Authentication is not implemented in Phase 01");
    if ((dev ? 1 : 0) + (demo ? 1 : 0) + (prod ? 1 : 0) != 1
        || (!dev && !properties.scanner().enabled()))
      throw new IllegalStateException(
          "Select exactly one supported profile and enable deployed scanning");
    Path root = properties.storage().mediaRoot();
    if (!dev && (!root.isAbsolute() || env.getProperty("OAS_LOG_ROOT", "").isBlank()))
      throw new IllegalStateException("Deployed media and log roots must be configured");
    for (String dir : new String[] {"incoming", "quarantine", "ready/images", "ready/documents"}) {
      Path path = Files.createDirectories(root.resolve(dir));
      if (!Files.getFileStore(path).equals(Files.getFileStore(root)))
        throw new IOException("Media directories must use the same filesystem");
    }
  }

  @Override
  public Health health() {
    try (var connection = dataSource.getConnection()) {
      Path root = properties.storage().mediaRoot();
      if (!connection.isValid(2)
          || Files.getFileStore(root).getUsableSpace() < properties.storage().minimumFreeBytes())
        return Health.down().build();
      for (String dir :
          new String[] {"incoming", "quarantine", "ready/images", "ready/documents"}) {
        Path probe = Files.createTempFile(root.resolve(dir), ".health-", ".tmp");
        Files.delete(probe);
      }
      return properties.scanner().enabled() && !scanner.ready()
          ? Health.down().build()
          : Health.up().build();
    } catch (Exception e) {
      return Health.down().build();
    }
  }
}
