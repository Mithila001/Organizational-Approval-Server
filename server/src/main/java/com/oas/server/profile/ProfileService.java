package com.oas.server.profile;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileService {
  @Schema(name = "EmployeeProfileFieldValue")
  public record FieldValue(
      ProfileFieldService.Field field, Object value, boolean editable, boolean retained) {}

  @Schema(name = "EmployeeProfile")
  public record Profile(
      UUID userId,
      String displayName,
      long version,
      List<FieldValue> fields,
      List<UUID> missingRequiredFieldIds,
      boolean photoPresent) {}

  private final JdbcTemplate jdbc;
  private final ProfileAccess access;
  private final ProfileValues values;

  public ProfileService(JdbcTemplate jdbc, ProfileAccess access) {
    this.jdbc = jdbc;
    this.access = access;
    this.values = new ProfileValues(jdbc);
  }

  @Transactional
  public Profile get(UUID actor, int credentials, UUID user, boolean includeRetained) {
    var target = access.authorize(actor, credentials, user, false);
    if (includeRetained && target.self())
      throw new com.oas.server.common.ForbiddenOperation("Administrative history access required");
    return view(target, includeRetained);
  }

  @Transactional
  public List<ProfileFieldService.Field> creationFields(
      UUID actor, int credentials, UUID role, UUID unit) {
    access.creation(actor, credentials, role, unit);
    return values.applicable(role);
  }

  @Transactional
  public Profile patch(
      UUID actor,
      int credentials,
      UUID user,
      long expected,
      String displayName,
      Map<UUID, Object> profileValues) {
    var target = access.authorize(actor, credentials, user, true);
    access.version(target, expected);
    if (displayName != null
        && (displayName.isBlank() || displayName.length() > 250 || displayName.indexOf(0) >= 0))
      throw com.oas.server.common.ContractProblem.invalid(
          "displayName", "Enter a display name of up to 250 characters.");
    values.patch(
        user,
        actor,
        values.applicable(target.role()),
        target.self(),
        profileValues == null ? Map.of() : profileValues);
    if (displayName != null)
      jdbc.update("UPDATE users SET display_name=? WHERE id=?", displayName.strip(), user);
    access.changed(
        actor,
        target,
        Map.of(
            "fieldIds",
            profileValues == null ? List.of() : profileValues.keySet(),
            "displayNameChanged",
            displayName != null,
            "version",
            expected + 1));
    return view(
        new ProfileAccess.Target(
            user,
            target.role(),
            target.unit(),
            displayName == null ? target.displayName() : displayName.strip(),
            expected + 1,
            target.self(),
            true),
        false);
  }

  private Profile view(ProfileAccess.Target target, boolean retained) {
    var stored = values.current(target.id());
    var fields = new ArrayList<FieldValue>();
    var missing = new ArrayList<UUID>();
    for (var field : values.applicable(target.role())) {
      if (target.self() && !field.definition().employeeVisible()) continue;
      boolean editable = target.self() ? field.definition().employeeEditable() : target.editable();
      fields.add(new FieldValue(field, stored.get(field.id()), editable, false));
      if (field.definition().required()
          && !stored.containsKey(field.id())
          && (!target.self() || field.definition().employeeEditable())) missing.add(field.id());
    }
    if (retained)
      for (var field : values.retained(target.id(), target.role()))
        fields.add(new FieldValue(field, stored.get(field.id()), false, true));
    boolean photo =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM user_profile_photos WHERE user_id=?)",
                Boolean.class,
                target.id()));
    return new Profile(
        target.id(),
        target.displayName(),
        target.version(),
        List.copyOf(fields),
        List.copyOf(missing),
        photo);
  }
}
