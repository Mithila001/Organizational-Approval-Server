package com.oas.server.workflow.validation;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record AuthorityChangeSet(
    Kind kind, Map<UUID, Actor> proposedActors, Set<UUID> affectedRoleIds) {
  public enum Kind {
    ROLE_CHANGE,
    ROLE_GRANTS,
    OVERRIDE,
    TRANSFER,
    DISABLE,
    ENABLE,
    ELIGIBILITY
  }

  public record Actor(
      UUID id,
      boolean ordinary,
      boolean available,
      UUID roleId,
      UUID unitId,
      Set<String> capabilities) {}
}
