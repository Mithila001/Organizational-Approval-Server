package com.oas.server.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RefreshTokenCleanup {
  private final JdbcTemplate jdbc;

  public RefreshTokenCleanup(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Scheduled(fixedDelayString = "${oas.security.refresh-cleanup-delay:PT6H}")
  @Transactional
  public void cleanExpiredFamilies() {
    new com.oas.server.common.AuthorizationGuard(jdbc).lock(false);
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT setup_state IN ('RESETTING','RESET_FAILED') FROM organization_settings WHERE id=1",
            Boolean.class))) return;
    jdbc.update(
        "DELETE FROM refresh_tokens WHERE id IN (SELECT t.id FROM refresh_tokens t JOIN refresh_sessions s ON s.id=t.session_id WHERE s.absolute_expires_at<=now() ORDER BY t.id LIMIT 1000)");
    jdbc.update(
        "DELETE FROM refresh_sessions WHERE id IN (SELECT s.id FROM refresh_sessions s WHERE s.absolute_expires_at<=now() AND NOT EXISTS(SELECT 1 FROM refresh_tokens t WHERE t.session_id=s.id) ORDER BY s.id LIMIT 1000)");
  }
}
