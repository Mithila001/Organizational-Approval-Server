package com.oas.server.profile;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.common.ContractProblem;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProfileValueValidationTest {
  @Test
  void definitionValidationCollectsIndependentFieldIssues() {
    var fields = new ProfileFieldService(null, null, null, null, null);
    var invalid =
        new ProfileFieldService.Definition(
            "Bad key", "", "", null, false, true, Set.of(), false, true, -1, null, null, List.of());
    var problem = assertThrows(ContractProblem.class, () -> fields.validate(invalid));
    assertEquals("INVALID_PROFILE_DEFINITION", problem.code());
    var issues = (List<Map<String, String>>) problem.properties().get("errors");
    assertEquals(
        Set.of(
            "definition.key",
            "definition.label",
            "definition.type",
            "definition.displayOrder",
            "definition.employeeEditable"),
        issues.stream()
            .map(issue -> issue.get("field"))
            .collect(java.util.stream.Collectors.toSet()));
  }

  @Test
  void scalarsHaveExactTypesAndBoundedNonExecutableValidation() {
    assertEquals("Employee", value(ProfileFieldService.Type.SHORT_TEXT, "  Employee  "));
    assertNull(value(ProfileFieldService.Type.SHORT_TEXT, "  "));
    assertEquals(false, value(ProfileFieldService.Type.BOOLEAN, false));
    assertThrows(
        IllegalArgumentException.class, () -> value(ProfileFieldService.Type.BOOLEAN, "false"));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.SHORT_TEXT, Map.of("script", "value")));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.SHORT_TEXT, "a".repeat(251)));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.LONG_TEXT, "a".repeat(4001)));
    assertEquals("+1 (555) 010-1234", value(ProfileFieldService.Type.PHONE, "+1 (555) 010-1234"));
    assertThrows(
        IllegalArgumentException.class, () -> value(ProfileFieldService.Type.PHONE, 1234567));
    assertEquals(
        "employee@example.test", value(ProfileFieldService.Type.EMAIL, "employee@example.test"));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.EMAIL, "employee@@example.test"));
    assertEquals("2024-02-29", value(ProfileFieldService.Type.DATE, "2024-02-29"));
    assertThrows(
        IllegalArgumentException.class, () -> value(ProfileFieldService.Type.DATE, "2025-02-29"));
    assertEquals(
        new BigDecimal("12.25000001"),
        value(ProfileFieldService.Type.NUMBER, new BigDecimal("12.25000001")));
    assertThrows(
        IllegalArgumentException.class, () -> value(ProfileFieldService.Type.NUMBER, "12.25"));
    assertThrows(
        IllegalArgumentException.class, () -> value(ProfileFieldService.Type.NUMBER, Double.NaN));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.NUMBER, new BigDecimal("0.000000001")));
    assertThrows(
        IllegalArgumentException.class,
        () -> value(ProfileFieldService.Type.NUMBER, new BigDecimal("1000000000000000000000000")));
    var bounded =
        new ProfileFieldService.Definition(
            "number",
            "Number",
            "",
            ProfileFieldService.Type.NUMBER,
            false,
            true,
            Set.of(),
            true,
            true,
            0,
            BigDecimal.ZERO,
            BigDecimal.TEN,
            List.of());
    assertThrows(
        IllegalArgumentException.class, () -> ProfileValueValidation.normalize(bounded, 11));
    var selected =
        new ProfileFieldService.Definition(
            "selection",
            "Selection",
            "",
            ProfileFieldService.Type.SINGLE_SELECT,
            false,
            true,
            Set.of(),
            true,
            true,
            0,
            null,
            null,
            List.of(
                new ProfileFieldService.Option("current", "Current", true),
                new ProfileFieldService.Option("retired", "Retired", false)));
    assertEquals("current", ProfileValueValidation.normalize(selected, "current"));
    assertThrows(
        IllegalArgumentException.class,
        () -> ProfileValueValidation.normalize(selected, "retired"));
    assertThrows(
        IllegalArgumentException.class,
        () -> ProfileValueValidation.normalize(selected, List.of("current")));
  }

  private static Object value(ProfileFieldService.Type type, Object value) {
    return ProfileValueValidation.normalize(
        new ProfileFieldService.Definition(
            "field", "Field", "", type, false, true, Set.of(), true, true, 0, null, null,
            List.of()),
        value);
  }
}
