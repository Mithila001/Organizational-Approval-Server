package com.oas.server.user;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.common.ContractProblem;
import org.junit.jupiter.api.Test;

class UsernameRulesTest {
  @Test
  void validatesRawInputThenCanonicalizesCase() {
    assertEquals("mithila01", UsernameRules.canonical("Mithila01"));
    assertEquals("a".repeat(128), UsernameRules.canonical("A".repeat(128)));
    for (String invalid :
        new String[] {
          "", "1user", " user", "user ", "user.name", "user_name", "user-name", "a".repeat(129)
        }) assertThrows(ContractProblem.class, () -> UsernameRules.canonical(invalid));
  }
}
