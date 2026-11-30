package com.oas.server.profile;

import com.oas.server.common.ContractProblem;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** Uses its caller's guarded transaction, including the account-provisioning transaction. */
public final class ProfileValues {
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
      throw new IllegalArgumentException("Invalid profile values");
    var writable = new LinkedHashMap<UUID, ProfileFieldService.Field>();
    for (var field : applicable) {
      if (!self || field.definition().employeeEditable()) writable.put(field.id(), field);
    }
    var changes = new LinkedHashMap<UUID, Object>();
    for (var entry : supplied.entrySet()) {
      var field = writable.get(entry.getKey());
      // One uniform error avoids revealing whether a private/inapplicable field exists.
      if (field == null) throw new IllegalArgumentException("Profile field is not writable");
      changes.put(
          field.id(), ProfileValueValidation.normalize(field.definition(), entry.getValue()));
    }
    var merged = current(user);
    changes.forEach(
        (id, value) -> {
          if (value == null) merged.remove(id);
          else merged.put(id, value);
        });
    var missing =
        writable.values().stream()
            .filter(field -> field.definition().required() && !merged.containsKey(field.id()))
            .map(ProfileFieldService.Field::id)
            .toList();
    if (!missing.isEmpty()) {
      throw new ContractProblem(
          HttpStatus.BAD_REQUEST,
          "PROFILE_REQUIRED",
          "Complete the required profile fields you can edit.",
          Map.of("fieldIds", missing));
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
