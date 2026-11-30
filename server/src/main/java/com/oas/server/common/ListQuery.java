package com.oas.server.common;

import java.util.Map;

public record ListQuery(int page, int size, String search, Direction direction) {
  public enum Direction {
    ASC,
    DESC
  }

  public ListQuery {
    if (search != null && search.length() > 250)
      throw new IllegalArgumentException("Search exceeds 250 characters");
    search = search == null ? "" : search.strip();
    direction = direction == null ? Direction.ASC : direction;
    if (page < 0 || size < 1 || size > 100)
      throw new IllegalArgumentException("Invalid list query");
  }

  public long offset() {
    return (long) page * size;
  }

  public String literalSubstring() {
    return "%" + search.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
  }

  public String orderBy(String key, Map<String, String> allowed, String idColumn) {
    String column = allowed.get(key);
    if (column == null) throw new IllegalArgumentException("Invalid sort key");
    return column + " " + direction.name() + ", " + idColumn;
  }
}
