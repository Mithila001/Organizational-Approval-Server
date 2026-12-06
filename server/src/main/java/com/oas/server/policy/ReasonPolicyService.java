package com.oas.server.policy;

import com.oas.server.common.ContractProblem;
import com.oas.server.common.ErrorDefinition;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReasonPolicyService {
  public enum Mode {
    REQUIRED,
    OPTIONAL,
    OFF
  }

  private static final Set<String> REQUIRED =
      Set.of(
          "letter.reject",
          "user.role_change",
          "user.transfer",
          "user.disable",
          "user.credentials_reset",
          "user.permission_override",
          "workflow.staffing_manage",
          "workflow.suspend_resume",
          "workflow.retire",
          "workflow.admission_manage",
          "system.role.permissions",
          "system.delegation.update",
          "system.scope.update",
          "system.factory_reset",
          "system.workflow.terminate");
  private static final Set<String> OPTIONAL =
      Set.of(
          "letter.verify",
          "letter.approve",
          "workflow.publish",
          "user.enable",
          "user.emergency_suspend",
          "system.role.update",
          "system.policy.update",
          "system.profile_field.update");
  private static final Set<String> OFF =
      Set.of("letter.submit", "letter.acknowledge", "workflow.edit_draft", "system.setup.finalize");
  private static final ErrorDefinition REASON_TOO_LONG =
      invalidReason("The reason must be at most 1000 characters.");
  private static final ErrorDefinition REASON_REQUIRED =
      invalidReason("Enter a reason for this operation.");
  private static final ErrorDefinition REASON_NOT_ALLOWED =
      invalidReason("Remove the reason for this operation.");

  private record Policy(Mode mode, long revision) {}

  private final JdbcTemplate jdbc;

  public ReasonPolicyService(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public static Map<String, Mode> defaults() {
    var result = new java.util.TreeMap<String, Mode>();
    REQUIRED.forEach(key -> result.put(key, Mode.REQUIRED));
    OPTIONAL.forEach(key -> result.put(key, Mode.OPTIONAL));
    OFF.forEach(key -> result.put(key, Mode.OFF));
    return Map.copyOf(result);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public String check(String operation, String rawReason) {
    Mode defaultMode;
    if (REQUIRED.contains(operation)) defaultMode = Mode.REQUIRED;
    else if (OPTIONAL.contains(operation)) defaultMode = Mode.OPTIONAL;
    else if (OFF.contains(operation)) defaultMode = Mode.OFF;
    else throw new IllegalStateException("Unknown reason operation");

    Policy policy;
    try {
      policy =
          jdbc.queryForObject(
              """
        SELECT COALESCE(p.mode,?),s.policy_revision FROM organization_settings s
        LEFT JOIN reason_policy_overrides p ON p.operation_key=? WHERE s.id=1
        """,
              (rs, n) -> new Policy(Mode.valueOf(rs.getString(1)), rs.getLong(2)),
              defaultMode.name(),
              operation);
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Organization settings are unavailable", missing);
    }
    String reason = rawReason == null ? "" : rawReason.strip();
    if (reason.length() > 1000
        || (reason.isEmpty() && policy.mode() == Mode.REQUIRED)
        || (!reason.isEmpty() && policy.mode() == Mode.OFF)) {
      ErrorDefinition definition =
          reason.length() > 1000
              ? REASON_TOO_LONG
              : policy.mode() == Mode.REQUIRED ? REASON_REQUIRED : REASON_NOT_ALLOWED;
      String detail = definition.detail();
      throw new ContractProblem(
          definition,
          Map.of(
              "mode",
              policy.mode(),
              "policyRevision",
              policy.revision(),
              "errors",
              java.util.List.of(
                  Map.of("field", "reason", "code", "REASON_POLICY_MISMATCH", "detail", detail))),
          null);
    }
    return reason.isEmpty() ? null : reason;
  }

  private static ErrorDefinition invalidReason(String detail) {
    return new ErrorDefinition(
        "REASON_POLICY_MISMATCH",
        HttpStatus.BAD_REQUEST,
        ErrorDefinition.FailureKind.EXPECTED,
        detail);
  }
}
