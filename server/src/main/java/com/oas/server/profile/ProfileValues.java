package com.oas.server.profile;

import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** Uses its caller's guarded transaction, including the account-provisioning transaction. */
public final class ProfileValues {
  private static final ErrorDefinition INVALID_PROFILE_VALUES =
      new ErrorDefinition(
          "INVALID_PROFILE_VALUES",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Review the profile values.");
  private static final ErrorDefinition PROFILE_REQUIRED =
      new ErrorDefinition(
          "PROFILE_REQUIRED",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Complete the required profile fields you can edit.");
  private static final ErrorDefinition PROFILE_FIELD_NOT_WRITABLE =
      new ErrorDefinition(
          "INVALID_PROFILE_VALUES",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Profile field is not writable.");

  private final JdbcTemplate jdbc;

  public ProfileValues(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public List<ProfileFieldService.Field> applicable(UUID role) {
    return jdbc.query(
        ProfileFieldService.COLUMNS
            + """
            WHERE f.lifecycle='ACTIVE' AND (f.all_roles OR EXISTS(
              SELECT 1 FROM profile_field_roles a WHERE a.field_id=f.id AND a.role_id=?))
            ORDER BY f.display_order,f.id
            """,
        ProfileFieldService::map,
        role);
  }

  Map<UUID, Object> current(UUID user) {
    var values = new LinkedHashMap<UUID, Object>();
    jdbc.query(
        "SELECT field_id,value::text FROM user_profile_values WHERE user_id=? ORDER BY field_id",
        (org.springframework.jdbc.core.RowCallbackHandler)
            rs ->
                values.put(
                    rs.getObject(1, UUID.class),
                    ProfileFieldService.JSON.readValue(rs.getString(2), Object.class)),
        user);
    return values;
  }

  public void initialize(UUID user, UUID role, UUID actor, Map<UUID, Object> supplied) {
    patch(user, actor, applicable(role), false, supplied == null ? Map.of() : supplied);
  }

  void patch(
      UUID user,
      UUID actor,
      List<ProfileFieldService.Field> applicable,
      boolean self,
      Map<UUID, Object> supplied) {
    if (supplied == null || supplied.size() > 100)
      throw new com.oas.server.common.InvalidInput(INVALID_PROFILE_VALUES);
    var writable = new LinkedHashMap<UUID, ProfileFieldService.Field>();
    for (var field : applicable) {
      if (!self || field.definition().employeeEditable()) writable.put(field.id(), field);
    }
    if (supplied.keySet().stream().anyMatch(id -> !writable.containsKey(id)))
      throw new com.oas.server.common.InvalidInput(PROFILE_FIELD_NOT_WRITABLE);
    var changes = new LinkedHashMap<UUID, Object>();
    var issues = new java.util.ArrayList<Map<String, String>>();
    var invalidFields = new java.util.HashSet<UUID>();
    for (var entry : supplied.entrySet()) {
      var field = writable.get(entry.getKey());
      try {
        changes.put(
            field.id(), ProfileValueValidation.normalize(field.definition(), entry.getValue()));
      } catch (ProfileValueValidation.InvalidValue invalid) {
        invalidFields.add(field.id());
        issues.add(
            Map.of(
                "field",
                "profileValues." + field.id(),
                "code",
                "INVALID_VALUE",
                "detail",
                invalid.getMessage()));
      }
    }
    var merged = current(user);
    changes.forEach(
        (id, value) -> {
          if (value == null) merged.remove(id);
          else merged.put(id, value);
        });
    var missing =
        writable.values().stream()
            .filter(
                field ->
                    field.definition().required()
                        && !merged.containsKey(field.id())
                        && !invalidFields.contains(field.id()))
            .map(ProfileFieldService.Field::id)
            .toList();
    if (!issues.isEmpty()) {
      throw new ContractProblem(
          INVALID_PROFILE_VALUES,
          Map.of("errors", appendRequiredIssues(issues, missing), "fieldIds", missing),
          null);
    }
    if (!missing.isEmpty()) {
      throw new ContractProblem(
          PROFILE_REQUIRED,
          Map.of("errors", appendRequiredIssues(List.of(), missing), "fieldIds", missing),
          null);
    }
    changes.forEach(
        (id, value) -> {
          if (value == null) {
            jdbc.update("DELETE FROM user_profile_values WHERE user_id=? AND field_id=?", user, id);
          } else {
            jdbc.update(
                """
                INSERT INTO user_profile_values(user_id,field_id,value,updated_by)
                VALUES(?,?,?::jsonb,?) ON CONFLICT(user_id,field_id) DO UPDATE
                SET value=EXCLUDED.value,updated_by=EXCLUDED.updated_by,updated_at=now(),version=user_profile_values.version+1
                """,
                user,
                id,
                ProfileFieldService.JSON.writeValueAsString(value),
                actor);
          }
        });
  }

  private static List<Map<String, String>> appendRequiredIssues(
      List<Map<String, String>> existing, List<UUID> missing) {
    var issues = new java.util.ArrayList<>(existing);
    for (UUID id : missing)
      issues.add(
          Map.of(
              "field", "profileValues." + id,
              "code", "REQUIRED",
              "detail", "Complete this required field."));
    return List.copyOf(issues);
  }

  List<ProfileFieldService.Field> retained(UUID user, UUID role) {
    return jdbc.query(
        ProfileFieldService.COLUMNS
            + """
            WHERE EXISTS(SELECT 1 FROM user_profile_values v WHERE v.user_id=? AND v.field_id=f.id)
              AND (f.lifecycle<>'ACTIVE' OR NOT (f.all_roles OR EXISTS(
                SELECT 1 FROM profile_field_roles a WHERE a.field_id=f.id AND a.role_id=?)))
            ORDER BY f.display_order,f.id
            """,
        ProfileFieldService::map,
        user,
        role);
  }
}
