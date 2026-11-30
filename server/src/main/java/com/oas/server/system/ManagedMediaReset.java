package com.oas.server.system;

import com.oas.server.common.FoundationProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Deletes only the four private, organization-owned media areas, retaining their directories. */
@Component
public class ManagedMediaReset {
  private static final List<String> AREAS =
      List.of("incoming", "quarantine", "ready/images", "ready/documents");
  private final FoundationProperties properties;
  private final Environment environment;

  public ManagedMediaReset(FoundationProperties properties, Environment environment) {
    this.properties = properties;
    this.environment = environment;
  }

  public String fingerprint() throws IOException {
    return digest(validatedRoot().toString());
  }

  public void clean(String expectedFingerprint) throws IOException {
    Path root = validatedRoot();
    if (!digest(root.toString()).equals(expectedFingerprint))
      throw new IOException("MEDIA_ROOT_CHANGED");
    // Validate every boundary before deleting anything. Startup creates these private areas.
    for (String area : AREAS) validateDirectory(root.resolve(area));
    long deadline = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
    int[] visited = {0};
    for (String area : AREAS) {
      Path target = root.resolve(area);
      Files.walkFileTree(
          target,
          new SimpleFileVisitor<>() {
            private void check(Path path) throws IOException {
              if (++visited[0] > 10_000 || System.nanoTime() > deadline)
                throw new IOException("MEDIA_CLEANUP_BATCH_LIMIT");
              if (Files.isSymbolicLink(path)
                  || !path.toAbsolutePath().normalize().startsWith(target)
                  || !path.equals(path.toRealPath(LinkOption.NOFOLLOW_LINKS)))
                throw new IOException("UNSAFE_MEDIA_PATH");
              // Recheck the parent as well: NOFOLLOW_LINKS alone does not protect ancestors.
              validateDirectory(path.getParent());
            }

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                throws IOException {
              check(dir);
              validateDirectory(dir);
              return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                throws IOException {
              check(file);
              if (!attrs.isRegularFile()) throw new IOException("UNSAFE_MEDIA_FILE");
              Files.deleteIfExists(file);
              return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException failure)
                throws IOException {
              if (failure != null) throw failure;
              if (!dir.equals(target)) {
                check(dir);
                Files.deleteIfExists(dir);
              }
              return FileVisitResult.CONTINUE;
            }
          });
    }
  }

  private Path validatedRoot() throws IOException {
    Path root = properties.storage().mediaRoot().toAbsolutePath().normalize();
    if (root.getParent() == null
        || root.equals(Path.of(System.getProperty("user.home")).toAbsolutePath().normalize()))
      throw new IOException("UNSAFE_MEDIA_ROOT");
    validateDirectory(root);
    for (String area : AREAS) {
      Path managed = root.resolve(area);
      protect(managed, properties.jwt().privateKey());
      protect(managed, properties.jwt().publicKey());
      protect(managed, Path.of(environment.getProperty("OAS_LOG_ROOT", "storage/logs")));
      String backup = environment.getProperty("OAS_BACKUP_ROOT");
      if (backup != null && !backup.isBlank()) protect(managed, Path.of(backup));
    }
    return root;
  }

  private static void protect(Path managed, Path protectedPath) throws IOException {
    if (protectedPath == null) return;
    Path configured = protectedPath.toAbsolutePath().normalize();
    if (configured.startsWith(managed)
        || Files.exists(configured, LinkOption.NOFOLLOW_LINKS)
            && configured.toRealPath().startsWith(managed))
      throw new IOException("DEPLOYMENT_PATH_IN_MEDIA_AREA");
  }

  private static void validateDirectory(Path directory) throws IOException {
    if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
        || !directory.equals(directory.toRealPath()))
      throw new IOException("UNSAFE_MEDIA_DIRECTORY");
  }

  static String digest(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
