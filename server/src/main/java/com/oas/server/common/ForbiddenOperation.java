package com.oas.server.common;

/** An authorization decision that deliberately denies an operation. */
public final class ForbiddenOperation extends SecurityException {
  private final ErrorDefinition definition;

  public ForbiddenOperation() {
    super(CommonErrors.FORBIDDEN.detail());
    this.definition = CommonErrors.FORBIDDEN;
  }

  public ErrorDefinition definition() {
    return definition;
  }
}
