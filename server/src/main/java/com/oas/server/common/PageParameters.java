package com.oas.server.common;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record PageParameters(@Min(0) int page, @Min(1) @Max(100) int size) {
  public static final int DEFAULT_SIZE = 20;
}
