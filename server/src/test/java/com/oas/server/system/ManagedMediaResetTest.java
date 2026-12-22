package com.oas.server.system;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.common.FoundationProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

class ManagedMediaResetTest {
  @TempDir Path temporary;

  @Test
  void deletesOnlyOwnedAreasAndPreservesDeploymentAndParent() throws Exception {
    Path root = mediaRoot(temporary);
    Path retained = Files.writeString(temporary.resolve("deployment-key"), "retain deployment");
    Path unknown =
        Files.writeString(root.resolve("outside-owned-areas"), "retain unknown root item");
    for (String area : List.of("incoming", "quarantine", "ready/images", "ready/documents"))
      Files.writeString(root.resolve(area).resolve("file"), "organization media");
    var cleaner = new ManagedMediaReset(properties(root), new MockEnvironment());
    cleaner.clean(cleaner.fingerprint());
    assertTrue(Files.isDirectory(root));
    assertEquals("retain deployment", Files.readString(retained));
    assertTrue(Files.exists(unknown));
    for (String area : List.of("incoming", "quarantine", "ready/images", "ready/documents")) {
      try (var files = Files.list(root.resolve(area))) {
        assertEquals(0, files.count());
      }
    }
  }

  @Test
  void rejectsSymlinksAndRootChangesWithoutTouchingTheirTargets() throws Exception {
    Path root = mediaRoot(temporary);
    Path outside = Files.writeString(temporary.resolve("retained"), "protected");
    try {
      Files.createSymbolicLink(root.resolve("incoming/link"), outside);
    } catch (UnsupportedOperationException | java.nio.file.FileSystemException unavailable) {
      org.junit.jupiter.api.Assumptions.abort("Host does not support symlink creation");
    }
    var cleaner = new ManagedMediaReset(properties(root), new MockEnvironment());
    assertThrows(IOException.class, () -> cleaner.clean(cleaner.fingerprint()));
    assertEquals("protected", Files.readString(outside));
    assertThrows(IOException.class, () -> cleaner.clean("0".repeat(64)));
  }

  @Test
  void refusesDeploymentLogsInsideDeletionArea() throws Exception {
    Path root = mediaRoot(temporary);
    var environment =
        new MockEnvironment()
            .withProperty("OAS_LOG_ROOT", root.resolve("incoming/logs").toString());
    var cleaner = new ManagedMediaReset(properties(root), environment);
    assertThrows(IOException.class, cleaner::fingerprint);
  }

  static Path mediaRoot(Path temporary) throws IOException {
    Path root = temporary.resolve("media");
    for (String area : List.of("incoming", "quarantine", "ready/images", "ready/documents"))
      Files.createDirectories(root.resolve(area));
    return root;
  }

  static FoundationProperties properties(Path root) {
    return new FoundationProperties(
        new FoundationProperties.Scanner(
            false, "localhost", 3310, Duration.ofSeconds(1), Duration.ofSeconds(2)),
        new FoundationProperties.Storage(root, 1),
        new FoundationProperties.Limits(1024, 4096, 3, 8192),
        new FoundationProperties.Jwt(
            false,
            "test",
            "test",
            null,
            null,
            Duration.ofMinutes(10),
            Duration.ofDays(7),
            Duration.ofDays(30)),
        List.of());
  }
}
