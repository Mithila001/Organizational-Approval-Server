package com.oas.server.security;

import java.util.Set;
import java.util.UUID;

public record AdministrativeScope(
    UnitMode unitMode, Set<UUID> units, WorkflowMode workflowMode, Set<UUID> workflows) {
  public enum UnitMode {
    OWN_UNIT,
    OWN_AND_SELECTED,
    ALL_UNITS
  }

  public enum WorkflowMode {
    SELECTED_WORKFLOWS,
    ALL_WORKFLOWS
  }

  public AdministrativeScope {
    units = Set.copyOf(units);
    workflows = Set.copyOf(workflows);
  }

  public boolean includesUnit(UUID own, UUID target) {
    return target != null
        && (target.equals(own)
            || unitMode == UnitMode.ALL_UNITS
            || (unitMode == UnitMode.OWN_AND_SELECTED && units.contains(target)));
  }

  public boolean includesWorkflow(UUID target) {
    return target != null
        && (workflowMode == WorkflowMode.ALL_WORKFLOWS || workflows.contains(target));
  }

  public boolean extended() {
    return unitMode != UnitMode.OWN_UNIT
        || workflowMode == WorkflowMode.ALL_WORKFLOWS
        || !workflows.isEmpty();
  }
}
