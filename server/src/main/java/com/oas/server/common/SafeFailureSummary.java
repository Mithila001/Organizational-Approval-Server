package com.oas.server.common;

/** Bounded operator diagnostics that omit exception messages and other potentially private data. */
public final class SafeFailureSummary {
  private SafeFailureSummary() {}

  public static String format(Throwable failure) {
    var summary = new StringBuilder();
    Throwable cause = failure;
    for (int depth = 0; cause != null && depth < 8; depth++, cause = cause.getCause()) {
      summary.append('\n').append(cause.getClass().getName());
      if (cause instanceof java.sql.SQLException sql
          && sql.getSQLState() != null
          && sql.getSQLState().matches("[0-9A-Z]{5}"))
        summary.append(" SQLSTATE=").append(sql.getSQLState());
      var frames = cause.getStackTrace();
      for (int frame = 0; frame < Math.min(frames.length, 12); frame++)
        summary.append("\n  at ").append(frames[frame]);
      var suppressed = cause.getSuppressed();
      for (int index = 0; index < Math.min(suppressed.length, 4); index++)
        summary.append("\n  suppressed: ").append(suppressed[index].getClass().getName());
    }
    return summary.toString();
  }
}
