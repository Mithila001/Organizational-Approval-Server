package com.oas.server.workflow;

import com.oas.server.common.ErrorDefinition;
import org.springframework.http.HttpStatus;

/** Safe request validation errors shared by workflow configuration and staffing operations. */
public final class WorkflowInputErrors {
  public static final ErrorDefinition TREE_EMPTY = invalid("Tree is empty");
  public static final ErrorDefinition TREE_INVALID =
      invalid("Invalid node or duplicate key or occupant");
  public static final ErrorDefinition TREE_ROOT_COUNT = invalid("Tree must have exactly one root");
  public static final ErrorDefinition TREE_CYCLE = invalid("Tree has a cycle");
  public static final ErrorDefinition TREE_PARENT_UNKNOWN = invalid("Unknown parent");
  public static final ErrorDefinition CREATION_REQUIRES_NEW_NODES =
      invalid("Creation requires new nodes");
  public static final ErrorDefinition WORKFLOW_NAME_INVALID = invalid("Invalid workflow name");
  public static final ErrorDefinition WORKFLOW_OCCUPANT_INELIGIBLE =
      invalid("Ineligible workflow occupant");
  public static final ErrorDefinition CONTINUING_NODE_INVALID = invalid("Invalid continuing node");
  public static final ErrorDefinition CONFIRMATION_REQUIRED =
      invalid("Explicit confirmation required");
  public static final ErrorDefinition WORKFLOW_TRANSITION_INVALID =
      invalid("Invalid workflow transition");
  public static final ErrorDefinition WORKFLOW_UPDATE_INVALID = invalid("Invalid workflow update");
  public static final ErrorDefinition WORKFLOW_OCCUPANTS_UNAVAILABLE =
      invalid("Workflow has unavailable occupants");
  public static final ErrorDefinition REPLACEMENT_REQUIRED = invalid("Replacement required");
  public static final ErrorDefinition SAME_OCCUPANT = invalid("Same occupant");
  public static final ErrorDefinition SWAP_INVALID = invalid("Invalid swap");
  public static final ErrorDefinition ASSIGNMENT_INVALID = invalid("Invalid assignment");
  public static final ErrorDefinition OCCUPANT_INELIGIBLE = invalid("Ineligible occupant");
  public static final ErrorDefinition CONTINUING_RESPONSIBILITY_MISMATCH =
      invalid("Occupant does not match continuing workflow responsibilities");
  public static final ErrorDefinition PAGINATION_INVALID = invalid("Invalid pagination");
  public static final ErrorDefinition PAGE_INVALID = invalid("Invalid page");

  private WorkflowInputErrors() {}

  private static ErrorDefinition invalid(String detail) {
    return new ErrorDefinition(
        "INVALID_REQUEST", HttpStatus.BAD_REQUEST, ErrorDefinition.FailureKind.EXPECTED, detail);
  }
}
