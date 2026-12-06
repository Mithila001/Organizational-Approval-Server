package com.oas.server.common;

import java.util.Map;
import org.springframework.http.HttpStatus;

public class ContractProblem extends RuntimeException {
  private final HttpStatus status;
  private final String code;
  private final Map<String, Object> properties;

  public ContractProblem(
      HttpStatus status, String code, String detail, Map<String, Object> properties) {
    super(detail);
    this.status = status;
    this.code = code;
    this.properties = Map.copyOf(properties);
  }

  public static ContractProblem invalid(String field, String detail) {
    return new ContractProblem(
        HttpStatus.BAD_REQUEST,
        "INVALID_REQUEST",
        detail,
        Map.of(
            "errors",
            java.util.List.of(Map.of("field", field, "code", "INVALID_VALUE", "detail", detail))));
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
