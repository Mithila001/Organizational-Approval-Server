package com.oas.server.user;

import com.oas.server.common.ContractProblem;
import java.util.Locale;

final class UsernameRules {
  private UsernameRules() {}

  static String canonical(String value) {
    if (value == null || !value.matches("[A-Za-z][A-Za-z0-9]{0,127}"))
      throw ContractProblem.invalid(
          "username", "Use 1 to 128 ASCII letters or digits, beginning with a letter.");
    return value.toLowerCase(Locale.ROOT);
  }
}
