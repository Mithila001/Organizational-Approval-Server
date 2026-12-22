package com.oas.server.security;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthorizationPolicyTest {
  @Test
  void deniedInheritedAuthorityStillProtectsTargetAndDelegationIsExplicit() {
    UUID role = UUID.randomUUID();
    UUID unit = UUID.randomUUID();
    UUID workflow = UUID.randomUUID();
    var scope =
        new AdministrativeScope(
            AdministrativeScope.UnitMode.OWN_UNIT,
            Set.of(),
            AdministrativeScope.WorkflowMode.SELECTED_WORKFLOWS,
            Set.of(workflow));
    var actor =
        new EffectiveAuthority(
            UUID.randomUUID(),
            EffectiveAuthority.PrincipalKind.ORDINARY,
            role,
            unit,
            "ACTIVE",
            true,
            true,
            true,
            0,
            false,
            Set.of("letter.read"),
            Set.of("user.disable"),
            Set.of(new EffectiveAuthority.Target("user.disable", role)),
            Set.of("letter.verify"),
            scope);
    assertTrue(AuthorizationPolicy.privileged(actor));
    assertThrows(
        SecurityException.class,
        () -> AuthorizationPolicy.requireCapability(actor, "user.disable"));
    AuthorizationPolicy.requireOverride(actor, "letter.verify");
    assertThrows(
        SecurityException.class, () -> AuthorizationPolicy.requireOverride(actor, "letter.read"));
    assertFalse(AuthorizationPolicy.permitsTarget(actor, "user.enable", role, unit));
    assertFalse(AuthorizationPolicy.permitsTarget(actor, "user.disable", role, UUID.randomUUID()));
    assertTrue(AuthorizationPolicy.permitsTarget(actor, "user.disable", role, unit));
    assertTrue(scope.includesWorkflow(workflow));
    assertFalse(scope.includesWorkflow(UUID.randomUUID()));
  }

  @Test
  void letterActionsRequireReadButAcknowledgementDoesNot() {
    for (String key :
        Set.of(
            "letter.edit",
            "letter.submit",
            "letter.verify",
            "letter.approve",
            "letter.reject",
            "letter.resubmit")) {
      assertThrows(
          com.oas.server.common.ContractProblem.class,
          () -> AuthorizationPolicy.validateCapabilities(Set.of(key)));
      AuthorizationPolicy.validateCapabilities(Set.of(key, "letter.read"));
    }
    AuthorizationPolicy.validateCapabilities(Set.of("letter.acknowledge"));
  }
}
