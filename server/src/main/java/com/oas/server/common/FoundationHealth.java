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
    if ((dev ? 1 : 0) + (demo ? 1 : 0) + (prod ? 1 : 0) != 1)
      throw new IllegalStateException("Select exactly one supported profile");
    if (!properties.scanner().enabled())
      org.slf4j.LoggerFactory.getLogger(getClass())
          .warn("Malware scanning is disabled. Valid uploads are stored without a malware scan.");
    Path root = properties.storage().mediaRoot().toAbsolutePath().normalize();
    if (!dev
        && (!properties.storage().mediaRoot().isAbsolute()
            || env.getProperty("OAS_LOG_ROOT", "").isBlank()))
      throw new IllegalStateException("Deployed media and log roots must be configured");
    var privatePermissions =
        java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
            java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    java.nio.file.attribute.FileAttribute<?>[] directoryAttributes =
        root.getFileSystem().supportedFileAttributeViews().contains("posix")
            ? new java.nio.file.attribute.FileAttribute<?>[] {privatePermissions}
            : new java.nio.file.attribute.FileAttribute<?>[0];
    Files.createDirectories(root, directoryAttributes);
    requirePrivateDirectory(root);
    for (String dir :
        new String[] {"incoming", "quarantine", "ready", "ready/images", "ready/documents"}) {
      Path path = Files.createDirectories(root.resolve(dir), directoryAttributes);
      requirePrivateDirectory(path);
      if (!Files.getFileStore(path).equals(Files.getFileStore(root)))
        throw new IOException("Media directories must use the same filesystem");
    }
  }

  public static Path requirePrivateDirectory(Path path) throws IOException {
    if (!Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)
        || !path.equals(path.toRealPath())) throw new IOException("Unsafe media directory");
    return path;
  }

  @Override
  public Health health() {
    try (var connection = dataSource.getConnection()) {
      Path root =
          requirePrivateDirectory(properties.storage().mediaRoot().toAbsolutePath().normalize());
      if (!connection.isValid(2)
          || Files.getFileStore(root).getUsableSpace() < properties.storage().minimumFreeBytes())
        return Health.down().build();
      try (var statement = connection.createStatement()) {
        statement.setQueryTimeout(2);
        try (var result =
            statement.executeQuery(
                """
                SELECT EXISTS (SELECT 1 FROM users WHERE principal_kind='SUPER_USER' AND account_status='ACTIVE')
                  AND EXISTS (SELECT 1 FROM permissions)
                  AND EXISTS (SELECT 1 FROM organization_settings WHERE id=1)
                  AND EXISTS (SELECT 1 FROM acknowledgement_policy WHERE id=1)
                """)) {
          if (!result.next() || !result.getBoolean(1)) return Health.down().build();
        }
      }
      for (String dir :
          new String[] {"incoming", "quarantine", "ready/images", "ready/documents"}) {
        Path probe =
            Files.createTempFile(requirePrivateDirectory(root.resolve(dir)), ".health-", ".tmp");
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
