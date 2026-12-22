package com.oas.server.common;

import java.util.List;

public record PageResult<T>(List<T> items, int page, int size, long totalItems, long totalPages) {
  public static <T> PageResult<T> of(List<T> items, ListQuery query, long total) {
    return new PageResult<>(
        List.copyOf(items), query.page(), query.size(), total, Math.ceilDiv(total, query.size()));
  }
}
