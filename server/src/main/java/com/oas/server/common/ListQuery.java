package com.oas.server.common;

import java.util.Map;

public record ListQuery(int page, int size, String search, Direction direction) {
  public enum Direction {
    ASC,
    DESC
  }

  public ListQuery {
    if (search != null && search.length() > 250)
      throw ContractProblem.invalid("search", "Search must be at most 250 characters.");
    search = search == null ? "" : search.strip();
    direction = direction == null ? Direction.ASC : direction;
    if (page < 0) throw ContractProblem.invalid("page", "Page must be zero or greater.");
    if (size < 1 || size > 100)
      throw ContractProblem.invalid("size", "Size must be between 1 and 100.");
  }

  public long offset() {
    return (long) page * size;
  }

  public String literalSubstring() {
    return "%" + search.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
  }

  public String orderBy(String key, Map<String, String> allowed, String idColumn) {
    String column = allowed.get(key);
    if (column == null) throw ContractProblem.invalid("sort", "Choose a supported sort field.");
    return column + " " + direction.name() + ", " + idColumn;
  }
}
