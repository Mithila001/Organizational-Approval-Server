package com.oas.server.common;

import java.util.Map;
import org.springframework.http.HttpStatus;

public class ContractProblem extends RuntimeException {
  private final ErrorDefinition definition;
  private final HttpStatus status;
  private final String code;
  private final Map<String, Object> properties;

  public ContractProblem(ErrorDefinition definition) {
    this(definition, Map.of(), null);
  }

  public ContractProblem(
      ErrorDefinition definition, Map<String, Object> properties, Throwable cause) {
    super(definition.detail(), cause);
    this.definition = definition;
    this.status = definition.status();
    this.code = definition.code();
    this.properties = Map.copyOf(properties);
  }

  public ErrorDefinition definition() {
    return definition;
  }

  public static ContractProblem invalid(String field, String detail) {
    return new ContractProblem(
        new ErrorDefinition(
            "INVALID_REQUEST",
            HttpStatus.BAD_REQUEST,
            ErrorDefinition.FailureKind.EXPECTED,
            detail),
        Map.of(
            "errors",
            java.util.List.of(Map.of("field", field, "code", "INVALID_VALUE", "detail", detail))),
        null);
  }

  public HttpStatus status() {
    return status;
  }

  public String code() {
    return code;
  }

  public Map<String, Object> properties() {
    return properties;
  }
}
