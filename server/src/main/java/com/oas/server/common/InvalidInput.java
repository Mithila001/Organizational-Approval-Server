package com.oas.server.common;

/** An intentionally rejected request or domain input. */
public final class InvalidInput extends IllegalArgumentException {
  private final ErrorDefinition definition;
  private final ApiErrors.Issue issue;

  private InvalidInput(ErrorDefinition definition, ApiErrors.Issue issue) {
    super(definition.detail());
    this.definition = definition;
    this.issue = issue;
  }

  public InvalidInput(ErrorDefinition definition) {
    this(definition, (ApiErrors.Issue) null);
  }

  public InvalidInput(ErrorDefinition definition, Throwable cause) {
    this(definition, null, cause);
  }

  private InvalidInput(ErrorDefinition definition, ApiErrors.Issue issue, Throwable cause) {
    super(definition.detail(), cause);
    this.definition = definition;
    this.issue = issue;
  }

  public InvalidInput(ErrorDefinition definition, String field) {
    this(definition, new ApiErrors.Issue(field, definition.code(), definition.detail()));
  }

  /*
   * Keep the exception type for existing service/controller catch contracts. Its wire semantics
   * now come exclusively from the selected definition.
   */
  public ErrorDefinition definition() {
    return definition;
  }

  public ApiErrors.Issue issue() {
    return issue;
  }
}
