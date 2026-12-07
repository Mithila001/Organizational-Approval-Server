package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class DevelopmentInitializationTest {
  @Test
  void trackedExampleIsVersionedBoundedAndContainsOnlyPasswordEnvironmentReferences()
      throws Exception {
    byte[] example = Files.readAllBytes(Path.of("config/dev-organization.example.json"));
    var config = DevelopmentInitialization.parse(example);
    assertEquals(1, config.schemaVersion());
    assertEquals(5, config.employees().size());
    assertTrue(
        config.employees().stream().allMatch(e -> e.passwordEnvironment().startsWith("OAS_DEV_")));
    assertTrue(
        config.profileFields().stream().noneMatch(DevelopmentInitialization.Field::required));
    assertTrue(config.roles().stream().noneMatch(r -> r.key().equals("super_user")));
  }

  @Test
  void refusesUnknownPropertiesSchemasDuplicateKeysAndOversizeWithoutQuotingInput() {
    for (String raw :
        java.util.List.of(
            "{\"schemaVersion\":2}",
            "{\"schemaVersion\":1,\"password\":\"must-never-be-in-errors\"}",
            "{\"schemaVersion\":1,\"schemaVersion\":1}",
            "{\"schemaVersion\":1} {\"schemaVersion\":1}")) {
      var error =
          assertThrows(
              IllegalArgumentException.class,
              () -> DevelopmentInitialization.parse(raw.getBytes(StandardCharsets.UTF_8)));
      assertFalse(error.getMessage().contains("must-never-be-in-errors"));
      assertNull(error.getCause());
    }
    assertThrows(
        IllegalArgumentException.class, () -> DevelopmentInitialization.parse(new byte[262145]));
  }
}
