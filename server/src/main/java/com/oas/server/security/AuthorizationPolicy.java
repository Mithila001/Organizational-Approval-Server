package com.oas.server.security;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public final class AuthorizationPolicy {
  private static final com.oas.server.common.ErrorDefinition INVALID_CAPABILITY =
      new com.oas.server.common.ErrorDefinition(
          "INVALID_CAPABILITY",
          HttpStatus.BAD_REQUEST,
          com.oas.server.common.ErrorDefinition.FailureKind.EXPECTED,
          "Letter actions require letter.read.");

  private AuthorizationPolicy() {}

  public static void requireProtected(EffectiveAuthority actor, ProtectedOperation operation) {
    if (!actor.available() || !actor.system()) throw new com.oas.server.common.ForbiddenOperation();
  }

  public static void requireCapability(EffectiveAuthority actor, String capability) {
    if (!actor.available() || actor.system() || !actor.capabilities().contains(capability))
      throw new com.oas.server.common.ForbiddenOperation();
  }

  public static boolean permitsTarget(EffectiveAuthority actor, String slot, UUID role, UUID unit) {
    return actor.available()
        && (actor.system()
            || (actor.scope().includesUnit(actor.unitId(), unit)
                && actor.targets().contains(new EffectiveAuthority.Target(slot, role))));
  }

  public static boolean privileged(EffectiveAuthority target) {
    return target.system()
        || target.scope().extended()
        || !target.targets().isEmpty()
        || !target.delegable().isEmpty()
        || List.of(target.capabilities(), target.inherited()).stream()
            .flatMap(java.util.Collection::stream)
            .anyMatch(key -> !key.startsWith("letter."));
  }

  public static void validateCapabilities(java.util.Set<String> capabilities) {
    if (!capabilities.contains("letter.read")
        && java.util.Set.of(
                "letter.edit",
                "letter.submit",
                "letter.verify",
                "letter.approve",
                "letter.reject",
                "letter.resubmit")
            .stream()
            .anyMatch(capabilities::contains)) {
      throw new com.oas.server.common.ContractProblem(INVALID_CAPABILITY);
    }
  }

  public static void requireOverride(EffectiveAuthority actor, String key) {
    if (!actor.system() && (!key.startsWith("letter.") || !actor.delegable().contains(key)))
      throw new com.oas.server.common.ForbiddenOperation();
  }
}
