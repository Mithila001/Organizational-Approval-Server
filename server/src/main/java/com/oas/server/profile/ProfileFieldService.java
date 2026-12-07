package com.oas.server.profile;

import com.oas.server.audit.AuditWriter;
import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import com.oas.server.common.ListQuery;
import com.oas.server.common.PageResult;
import com.oas.server.policy.ReasonPolicyService;
import com.oas.server.security.AccountAuthorityReader;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ProfileFieldService {
  private static final ErrorDefinition PROFILE_FIELD_LIMIT_DRAFT =
      conflict("PROFILE_FIELD_LIMIT", "At most 100 draft or active profile fields are supported.");
  private static final ErrorDefinition PROFILE_FIELD_LIMIT_ACTIVE =
      conflict("PROFILE_FIELD_LIMIT", "At most 100 active fields are supported.");
  private static final ErrorDefinition PROFILE_FIELD_RETIRED =
      conflict("PROFILE_FIELD_RETIRED", "Reactivate the field before editing it.");
  private static final ErrorDefinition PROFILE_FIELD_IMMUTABLE =
      conflict("PROFILE_FIELD_IMMUTABLE", "Published field key and type are immutable.");
  private static final ErrorDefinition PROFILE_OPTION_RETAINED =
      conflict(
          "PROFILE_OPTION_RETAINED",
          "Retire published options rather than removing their identity.");
  private static final ErrorDefinition PROFILE_VALUE_INCOMPATIBLE =
      conflict(
          "PROFILE_VALUE_INCOMPATIBLE", "The proposed bounds exclude retained profile values.");
  private static final ErrorDefinition MAINTENANCE_ACTIVE =
      conflict("MAINTENANCE_ACTIVE", "Maintenance is in progress.");
  private static final ErrorDefinition STALE_VERSION =
      conflict("STALE_VERSION", "Profile field changed.");
  private static final ErrorDefinition SETUP_INCOMPLETE =
      conflict("SETUP_INCOMPLETE", "Organization setup is incomplete.");
  private static final ErrorDefinition STALE_PROFILE_VERSION =
      conflict("STALE_VERSION", "The account profile has changed.");
  private static final ErrorDefinition INVALID_PROFILE_DEFINITION =
      new ErrorDefinition(
          "INVALID_PROFILE_DEFINITION",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Review the profile field definition.");
  private static final ErrorDefinition INVALID_PROFILE_FIELD_STATE =
      new ErrorDefinition(
          "INVALID_PROFILE_FIELD_STATE",
          HttpStatus.BAD_REQUEST,
          ErrorDefinition.FailureKind.EXPECTED,
          "Invalid profile field state.");

  @Schema(name = "EmployeeProfileFieldType")
  public enum Type {
    SHORT_TEXT,
    LONG_TEXT,
    NUMBER,
    DATE,
    EMAIL,
    PHONE,
    BOOLEAN,
    SINGLE_SELECT
  }

  @Schema(name = "EmployeeProfileFieldOption")
  public record Option(
      @NotBlank @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}") String key,
      @NotBlank @Size(max = 250) String label,
      boolean active) {}

  @Schema(name = "EmployeeProfileFieldDefinition")
  public record Definition(
      @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}") String key,
      @NotBlank @Size(max = 250) String label,
      @Size(max = 1000) String helpText,
      @NotNull Type type,
      boolean required,
      boolean allRoles,
      @Size(max = 1000) Set<@NotNull UUID> roleIds,
      boolean employeeVisible,
      boolean employeeEditable,
      @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(10000)
          int displayOrder,
      BigDecimal minimum,
      BigDecimal maximum,
      @Size(max = 100) List<@NotNull @Valid Option> options) {}

  @Schema(name = "EmployeeProfileField")
  public record Field(UUID id, Definition definition, String state, long version) {}

  static final JsonMapper JSON =
      JsonMapper.builder()
          .enable(tools.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
          .build();
  static final String COLUMNS =
      """
      SELECT f.*,COALESCE((SELECT jsonb_agg(r.role_id ORDER BY r.role_id)
        FROM profile_field_roles r WHERE r.field_id=f.id),'[]'::jsonb)::text AS role_ids
      FROM profile_field_definitions f
      """;
  private final JdbcTemplate jdbc;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final ReasonPolicyService reasons;
  private final AuditWriter audit;

  public ProfileFieldService(
      JdbcTemplate jdbc,
      AuthorizationGuard guard,
      AccountAuthorityReader accounts,
      ReasonPolicyService reasons,
      AuditWriter audit) {
    this.jdbc = jdbc;
    this.guard = guard;
    this.accounts = accounts;
    this.reasons = reasons;
    this.audit = audit;
  }

  @Transactional
  public PageResult<Field> list(UUID actor, int credentials, ListQuery query, String state) {
    protect(actor, credentials, false);
    if (state != null && !Set.of("DRAFT", "ACTIVE", "RETIRED").contains(state)) throw invalid();
    String filter =
        " WHERE (?::text IS NULL OR f.lifecycle=?) AND (f.field_key ILIKE ? ESCAPE '!' OR f.label ILIKE ? ESCAPE '!')";
    Object[] parameters = {state, state, query.literalSubstring(), query.literalSubstring()};
    long count =
        jdbc.queryForObject(
            "SELECT count(*) FROM profile_field_definitions f" + filter, Long.class, parameters);
    var args = new ArrayList<Object>(java.util.Arrays.asList(parameters));
    args.add(query.size());
    args.add(query.offset());
    var fields =
        jdbc.query(
            COLUMNS
                + filter
                + " ORDER BY f.display_order "
                + query.direction().name()
                + ",f.id LIMIT ? OFFSET ?",
            ProfileFieldService::map,
            args.toArray());
    return PageResult.of(fields, query, count);
  }

  @Transactional
  public Field get(UUID actor, int credentials, UUID id) {
    protect(actor, credentials, false);
    return selectedField(id);
  }

  @Transactional
  public Field create(UUID actor, int credentials, Definition raw, String rawReason) {
    protect(actor, credentials, true);
    Definition definition = validate(raw);
    String reason = reasons.check("system.profile_field.update", rawReason);
    // Published definitions are bounded separately; bound drafts as well to keep setup practical.
    if (jdbc.queryForObject(
            "SELECT count(*) FROM profile_field_definitions WHERE lifecycle<>'RETIRED'", Long.class)
        >= 100) throw problem(PROFILE_FIELD_LIMIT_DRAFT);
    UUID id = UUID.randomUUID();
    try {
      jdbc.update(
          """
        INSERT INTO profile_field_definitions(id,field_key,label,help_text,value_type,required,
        all_roles,employee_visible,employee_editable,display_order,min_value,max_value,options)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb)
        """,
          id,
          definition.key(),
          definition.label(),
          definition.helpText(),
          definition.type().name(),
          definition.required(),
          definition.allRoles(),
          definition.employeeVisible(),
          definition.employeeEditable(),
          definition.displayOrder(),
          definition.minimum(),
          definition.maximum(),
          JSON.writeValueAsString(definition.options()));
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict =
          com.oas.server.common.UniqueConstraintErrors.translate(
              failure, "profile_field_definitions_field_key_key");
      if (conflict != null) throw conflict;
      throw failure;
    }
    roles(id, definition.roleIds());
    changed(actor, id, reason, "CREATE");
    return load(id);
  }

  @Transactional
  public Field update(
      UUID actor, int credentials, UUID id, long expected, Definition raw, String rawReason) {
    protect(actor, credentials, true);
    Field before = selectedField(id);
    checkVersion(before, expected);
    Definition definition = validate(raw);
    if (before.state().equals("RETIRED")) throw problem(PROFILE_FIELD_RETIRED);
    boolean published =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT published_at IS NOT NULL FROM profile_field_definitions WHERE id=?",
                Boolean.class,
                id));
    if (published) {
      if (!definition.key().equals(before.definition().key())
          || definition.type() != before.definition().type())
        throw problem(PROFILE_FIELD_IMMUTABLE);
      Set<String> keys =
          definition.options().stream()
              .map(Option::key)
              .collect(java.util.stream.Collectors.toSet());
      if (before.definition().options().stream().anyMatch(o -> !keys.contains(o.key())))
        throw problem(PROFILE_OPTION_RETAINED);
      if (definition.type() == Type.NUMBER
          && Boolean.TRUE.equals(
              jdbc.queryForObject(
                  """
          SELECT EXISTS(SELECT 1 FROM user_profile_values WHERE field_id=?
            AND ((?::numeric IS NOT NULL AND (value #>> '{}')::numeric<?)
              OR (?::numeric IS NOT NULL AND (value #>> '{}')::numeric>?)))
          """,
                  Boolean.class,
                  id,
                  definition.minimum(),
                  definition.minimum(),
                  definition.maximum(),
                  definition.maximum()))) throw problem(PROFILE_VALUE_INCOMPATIBLE);
    }
    String reason = reasons.check("system.profile_field.update", rawReason);
    try {
      jdbc.update(
          """
        UPDATE profile_field_definitions SET field_key=?,label=?,help_text=?,value_type=?,required=?,
        all_roles=?,employee_visible=?,employee_editable=?,display_order=?,min_value=?,max_value=?,
        options=?::jsonb,version=version+1,updated_at=now() WHERE id=?
        """,
          definition.key(),
          definition.label(),
          definition.helpText(),
          definition.type().name(),
          definition.required(),
          definition.allRoles(),
          definition.employeeVisible(),
          definition.employeeEditable(),
          definition.displayOrder(),
          definition.minimum(),
          definition.maximum(),
          JSON.writeValueAsString(definition.options()),
          id);
    } catch (org.springframework.dao.DataAccessException failure) {
      var conflict =
          com.oas.server.common.UniqueConstraintErrors.translate(
              failure, "profile_field_definitions_field_key_key");
      if (conflict != null) throw conflict;
      throw failure;
    }
    jdbc.update("DELETE FROM profile_field_roles WHERE field_id=?", id);
    roles(id, definition.roleIds());
    changed(actor, id, reason, "UPDATE");
    return load(id);
  }

  @Transactional
  public Field transition(
      UUID actor, int credentials, UUID id, long expected, String state, String rawReason) {
    protect(actor, credentials, true);
    if (state == null || !Set.of("ACTIVE", "RETIRED").contains(state)) throw invalid();
    Field before = selectedField(id);
    checkVersion(before, expected);
    if (before.state().equals(state)) return before;
    if (state.equals("ACTIVE")) {
      validate(before.definition());
      if (jdbc.queryForObject(
              "SELECT count(*) FROM profile_field_definitions WHERE lifecycle='ACTIVE'", Long.class)
          >= 100) throw problem(PROFILE_FIELD_LIMIT_ACTIVE);
    }
    String reason = reasons.check("system.profile_field.update", rawReason);
    jdbc.update(
        """
        UPDATE profile_field_definitions SET lifecycle=?,published_at=CASE WHEN ?='ACTIVE'
        THEN COALESCE(published_at,now()) ELSE published_at END,version=version+1,updated_at=now() WHERE id=?
        """,
        state,
        state,
        id);
    changed(actor, id, reason, state);
    return load(id);
  }

  /** Called under the setup transaction's guard; no ordinary account or workflow is required. */
  public List<String> readinessIssues() {
    return Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM profile_field_definitions WHERE lifecycle='DRAFT')",
                Boolean.class))
        ? List.of("PROFILE_DRAFT_FIELDS")
        : List.of();
  }

  private void protect(UUID id, int credentials, boolean exclusive) {
    guard.acquire(exclusive);
    var actor = accounts.read(id);
    if (!actor.available()
        || actor.mustChangePassword()
        || !actor.system()
        || actor.credentialVersion() != credentials)
      throw new com.oas.server.common.ForbiddenOperation();
    String state =
        java.util.Objects.requireNonNull(
            jdbc.queryForObject(
                "SELECT (SELECT setup_state FROM organization_settings WHERE id=1)", String.class),
            "Organization settings are unavailable");
    if (!Set.of("INITIALIZING", "ACTIVE").contains(state)) throw problem(MAINTENANCE_ACTIVE);
  }

  Definition validate(Definition value) {
    var issues = new ArrayList<Map<String, String>>();
    if (value == null) {
      issues.add(definitionIssue("definition", "Provide a profile field definition."));
      throw invalidDefinition(issues);
    }
    if (value.key() == null || !value.key().matches("[a-z][a-z0-9_]{0,63}"))
      issues.add(definitionIssue("definition.key", "Use a lowercase key beginning with a letter."));
    if (value.label() == null || value.label().isBlank() || value.label().length() > 250)
      issues.add(definitionIssue("definition.label", "Enter a label of at most 250 characters."));
    if (value.type() == null)
      issues.add(definitionIssue("definition.type", "Choose a field type."));
    if (value.displayOrder() < 0 || value.displayOrder() > 10000)
      issues.add(definitionIssue("definition.displayOrder", "Use an order from 0 to 10000."));
    if (value.employeeEditable() && !value.employeeVisible())
      issues.add(
          definitionIssue("definition.employeeEditable", "Editable fields must be visible."));
    String help = value.helpText() == null ? "" : value.helpText().strip();
    if (help.length() > 1000 || help.indexOf(0) >= 0)
      issues.add(definitionIssue("definition.helpText", "Use at most 1000 characters."));
    if (value.label() != null && value.label().indexOf(0) >= 0)
      issues.add(
          definitionIssue("definition.label", "The label contains an unsupported character."));
    Set<UUID> roles = value.roleIds() == null ? Set.of() : value.roleIds();
    if (roles.size() > 1000
        || roles.stream().anyMatch(java.util.Objects::isNull)
        || (value.allRoles() && !roles.isEmpty())
        || (!value.allRoles() && roles.isEmpty()))
      issues.add(
          definitionIssue("definition.roleIds", "Choose applicable roles or select all roles."));
    for (UUID role : roles.stream().filter(java.util.Objects::nonNull).toList()) {
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM roles WHERE id=? AND role_key<>'super_user' AND active)",
              Boolean.class,
              role)))
        issues.add(
            definitionIssue("definition.roleIds", "One or more selected roles are unavailable."));
    }
    var options = value.options() == null ? List.<Option>of() : value.options();
    if (value.type() != null && value.type() != Type.SINGLE_SELECT && !options.isEmpty())
      issues.add(definitionIssue("definition.options", "Review the options for this field type."));
    var keys = new HashSet<String>();
    for (int index = 0; index < options.size(); index++) {
      var option = options.get(index);
      if (option == null
          || option.key() == null
          || !option.key().matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")
          || option.label() == null
          || option.label().isBlank()
          || option.label().length() > 250
          || option.label().indexOf(0) >= 0
          || !keys.add(option.key()))
        issues.add(
            definitionIssue(
                "definition.options[" + index + "]", "Check this option's key and label."));
    }
    if (value.options() != null && value.options().size() > 100)
      issues.add(definitionIssue("definition.options", "Use at most 100 options."));
    if (value.type() == Type.SINGLE_SELECT
        && options.stream().noneMatch(o -> o != null && o.active()))
      issues.add(definitionIssue("definition.options", "A select field needs an active option."));
    if (value.type() != null
        && value.type() != Type.NUMBER
        && (value.minimum() != null || value.maximum() != null))
      issues.add(
          definitionIssue("definition.minimum", "Numeric bounds apply only to number fields."));
    if (value.minimum() != null
        && value.maximum() != null
        && value.minimum().compareTo(value.maximum()) > 0)
      issues.add(definitionIssue("definition.maximum", "Maximum must be at least the minimum."));
    if (java.util.stream.Stream.of(value.minimum(), value.maximum())
        .filter(java.util.Objects::nonNull)
        .anyMatch(n -> n.precision() > 24 || Math.abs(n.scale()) > 8))
      issues.add(
          definitionIssue("definition.minimum", "Use numeric bounds with supported precision."));
    if (!issues.isEmpty()) throw invalidDefinition(issues);
    return new Definition(
        value.key(),
        value.label().strip(),
        help,
        value.type(),
        value.required(),
        value.allRoles(),
        Set.copyOf(roles),
        value.employeeVisible(),
        value.employeeEditable(),
        value.displayOrder(),
        value.minimum(),
        value.maximum(),
        List.copyOf(options));
  }

  private void roles(UUID id, Set<UUID> roles) {
    for (UUID role : roles)
      jdbc.update("INSERT INTO profile_field_roles(field_id,role_id) VALUES (?,?)", id, role);
  }

  private Field selectedField(UUID id) {
    try {
      return load(id);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new com.oas.server.common.ContractProblem(
          com.oas.server.common.CommonErrors.RESOURCE_NOT_FOUND);
    }
  }

  private Field load(UUID id) {
    return jdbc.queryForObject(COLUMNS + " WHERE f.id=?", ProfileFieldService::map, id);
  }

  private static void checkVersion(Field field, long expected) {
    if (expected < 0 || field.version() != expected) throw problem(STALE_VERSION);
  }

  private void changed(UUID actor, UUID id, String reason, String action) {
    jdbc.update("UPDATE organization_settings SET version=version+1 WHERE id=1");
    audit.append(
        UUID.randomUUID(),
        actor,
        false,
        "system.profile_field.update",
        "profile_field",
        id,
        reason,
        audit.actorSnapshot(actor),
        JSON.writeValueAsString(Map.of("change", action)),
        List.of());
  }

  static Field map(ResultSet rs, int row) throws SQLException {
    var roles = new HashSet<UUID>();
    JSON.readTree(rs.getString("role_ids")).forEach(v -> roles.add(UUID.fromString(v.asString())));
    var options = new ArrayList<Option>();
    JSON.readTree(rs.getString("options"))
        .forEach(
            v ->
                options.add(
                    new Option(
                        v.path("key").asString(),
                        v.path("label").asString(),
                        v.path("active").asBoolean())));
    Definition definition =
        new Definition(
            rs.getString("field_key"),
            rs.getString("label"),
            rs.getString("help_text"),
            Type.valueOf(rs.getString("value_type")),
            rs.getBoolean("required"),
            rs.getBoolean("all_roles"),
            Set.copyOf(roles),
            rs.getBoolean("employee_visible"),
            rs.getBoolean("employee_editable"),
            rs.getInt("display_order"),
            rs.getBigDecimal("min_value"),
            rs.getBigDecimal("max_value"),
            List.copyOf(options));
    return new Field(
        rs.getObject("id", UUID.class),
        definition,
        rs.getString("lifecycle"),
        rs.getLong("version"));
  }

  private static ContractProblem problem(ErrorDefinition definition) {
    return new ContractProblem(definition);
  }

  static ContractProblem setupIncomplete() {
    return problem(SETUP_INCOMPLETE);
  }

  static ContractProblem staleProfileVersion() {
    return problem(STALE_PROFILE_VERSION);
  }

  private static ErrorDefinition conflict(String code, String detail) {
    return new ErrorDefinition(
        code, HttpStatus.CONFLICT, ErrorDefinition.FailureKind.EXPECTED, detail);
  }

  private static Map<String, String> definitionIssue(String field, String detail) {
    return Map.of("field", field, "code", "INVALID_VALUE", "detail", detail);
  }

  private static ContractProblem invalidDefinition(List<Map<String, String>> issues) {
    return new ContractProblem(
        INVALID_PROFILE_DEFINITION, Map.of("errors", List.copyOf(issues)), null);
  }

  private static IllegalArgumentException invalid() {
    return new com.oas.server.common.InvalidInput(INVALID_PROFILE_FIELD_STATE);
  }
}
