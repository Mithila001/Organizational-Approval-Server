package com.oas.server.security;

import java.util.Set;
import java.util.UUID;

public record EffectiveAuthority(
    UUID id,
    PrincipalKind kind,
    UUID roleId,
    UUID unitId,
    String status,
    boolean roleActive,
    boolean unitActive,
    boolean available,
    int credentialVersion,
    boolean mustChangePassword,
    Set<String> capabilities,
    Set<String> inherited,
    Set<Target> targets,
    Set<String> delegable,
    AdministrativeScope scope) {
  public enum PrincipalKind {
    ORDINARY,
    SUPER_USER
  }

  public record Target(String operation, UUID roleId) {}

  public EffectiveAuthority {
    capabilities = Set.copyOf(capabilities);
    inherited = Set.copyOf(inherited);
    targets = Set.copyOf(targets);
    delegable = Set.copyOf(delegable);
  }

  public boolean system() {
    return kind == PrincipalKind.SUPER_USER;
  }
}
