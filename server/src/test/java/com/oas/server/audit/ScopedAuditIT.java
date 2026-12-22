package com.oas.server.audit;

import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.ListQuery;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@Testcontainers
class ScopedAuditIT {
  @Container static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18.4");
  private static final AuditReader.Filter ALL =
      new AuditReader.Filter(null, null, null, null, null, null);

  @Test
  void requiresWholeEventScopeAndProjectsOnlySafeMetadataUnderCurrentAuthority() {
    var f = new Fixture();
    UUID visible =
        f.event(
            "workflow.publish",
            "workflow",
            f.workflow,
            "{\"body\":\"PRIVATE_BODY_SENTINEL\",\"title\":\"HIDDEN_TITLE_SENTINEL\",\"password\":\"CREDENTIAL_SENTINEL\"}",
            List.of(f.own));
    UUID multiunit =
        f.event("workflow.staffing_manage", "workflow", f.workflow, "{}", List.of(f.own, f.other));
    UUID otherWorkflow =
        f.event("workflow.publish", "workflow", f.secondWorkflow, "{}", List.of(f.own));
    UUID multiWorkflow =
        f.event(
            "workflow.change",
            "workflow",
            f.workflow,
            "{\"workflowIds\":[\"" + f.workflow + "\",\"" + f.secondWorkflow + "\"]}",
            List.of(f.own));
    UUID protectedEvent = f.event("system.scope.update", "user", f.target, "{}", List.of(f.own));
    UUID visibleUser =
        f.event(
            "user.disable",
            "user",
            f.target,
            "{\"beforeStatus\":\"ACTIVE\",\"afterStatus\":\"DISABLED\",\"afterVersion\":2,\"privateProfile\":{\"secret\":\"PROFILE_SENTINEL\"}}",
            List.of(f.own));
    UUID hiddenRole = f.event("user.disable", "user", f.restrictedTarget, "{}", List.of(f.own));
    UUID transfer =
        f.event(
            "user.role_change",
            "user",
            f.target,
            "{\"beforeRole\":\"" + f.restrictedRole + "\",\"afterRole\":\"" + f.targetRole + "\"}",
            List.of(f.own));
    UUID emptyWorkflow = f.event("workflow.edit_draft", "workflow", f.workflow, "{}", List.of());
    UUID unknown = f.event("future.unknown", "future_kind", UUID.randomUUID(), "{}", List.of());
    UUID unknownWorkflow =
        f.event("workflow.unknown", "workflow", UUID.randomUUID(), "{}", List.of(f.own));
    Set<UUID> expected = new HashSet<>(Set.of(visible, visibleUser, emptyWorkflow));
    assertEquals(expected, f.ids());
    for (UUID hidden :
        List.of(
            multiunit,
            otherWorkflow,
            multiWorkflow,
            protectedEvent,
            hiddenRole,
            transfer,
            unknown,
            unknownWorkflow))
      assertThrows(
          EmptyResultDataAccessException.class,
          () -> f.tx(() -> f.reader.detail(f.auditor, 0, hidden)));

    var search = new ListQuery(0, 1, "workflow", ListQuery.Direction.ASC);
    var first = f.tx(() -> f.reader.list(f.auditor, 0, ALL, search, "occurredAt"));
    var second =
        f.tx(
            () ->
                f.reader.list(
                    f.auditor,
                    0,
                    ALL,
                    new ListQuery(1, 1, "workflow", ListQuery.Direction.ASC),
                    "occurredAt"));
    assertEquals(2, first.totalItems());
    assertEquals(2, second.totalItems());
    assertNotEquals(first.items().getFirst().id(), second.items().getFirst().id());
    assertEquals(
        0,
        f.tx(
                () ->
                    f.reader.list(
                        f.auditor,
                        0,
                        ALL,
                        new ListQuery(0, 20, "SENTINEL", ListQuery.Direction.ASC),
                        "action"))
            .totalItems());
    var event = f.tx(() -> f.reader.detail(f.auditor, 0, visible));
    String publicJson = new JsonMapper().writeValueAsString(event);
    assertFalse(publicJson.contains("SENTINEL"));
    assertEquals(f.workflow, event.context().workflowId());
    assertEquals("Auditor snapshot", event.actorSnapshot().displayName());
    f.jdbc.update("UPDATE organizational_units SET name='Renamed office' WHERE id=?", f.own.id());
    assertEquals(
        "Original office",
        f.tx(() -> f.reader.detail(f.auditor, 0, visible)).affectedUnits().getFirst().name());
    assertEquals(
        "DISABLED", f.tx(() -> f.reader.detail(f.auditor, 0, visibleUser)).context().afterStatus());
    assertEquals(
        2L, f.tx(() -> f.reader.detail(f.auditor, 0, visibleUser)).context().afterVersion());

    assertEquals(11, f.tx(() -> f.reader.list(f.system, 0, ALL, 0, 100)).totalItems());
    assertFalse(
        new JsonMapper()
            .writeValueAsString(f.tx(() -> f.reader.detail(f.system, 0, visible)))
            .contains("SENTINEL"),
        "Protected audit administration is not a Letter-content grant");
    f.jdbc.update(
        "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES (?,?)",
        f.auditor,
        f.secondWorkflow);
    expected.add(otherWorkflow);
    expected.add(multiWorkflow);
    assertEquals(expected, f.ids());
    f.jdbc.update(
        "INSERT INTO user_unit_scopes(user_id,mode) VALUES (?,'OWN_AND_SELECTED')", f.auditor);
    f.jdbc.update(
        "INSERT INTO user_unit_scope_units(user_id,unit_id) VALUES (?,?)", f.auditor, f.other.id());
    expected.add(multiunit);
    assertEquals(expected, f.ids());
    f.jdbc.update(
        "INSERT INTO role_operation_targets VALUES (?,'user.read',?)",
        f.auditRole,
        f.restrictedRole);
    expected.add(hiddenRole);
    expected.add(transfer);
    assertEquals(expected, f.ids());
    assertFalse(f.ids().contains(protectedEvent));
    assertFalse(f.ids().contains(unknown));
    f.jdbc.update(
        "INSERT INTO user_permission_overrides SELECT ?,id,'DENY' FROM permissions WHERE permission_key='audit.read'",
        f.auditor);
    assertThrows(
        SecurityException.class, () -> f.tx(() -> f.reader.list(f.auditor, 0, ALL, 0, 20)));
    assertThrows(SecurityException.class, () -> f.tx(() -> f.reader.detail(f.auditor, 0, visible)));
    assertThrows(
        SecurityException.class, () -> f.tx(() -> f.reader.list(f.system, 99, ALL, 0, 20)));
  }

  private static final class Fixture {
    final JdbcTemplate jdbc;
    final TransactionTemplate transaction;
    final AuditWriter writer;
    final AuditReader reader;
    final UUID auditRole = UUID.randomUUID(),
        targetRole = UUID.randomUUID(),
        restrictedRole = UUID.randomUUID();
    final UUID auditor = UUID.randomUUID(),
        target = UUID.randomUUID(),
        restrictedTarget = UUID.randomUUID(),
        system = UUID.randomUUID();
    final UUID workflow = UUID.randomUUID(), secondWorkflow = UUID.randomUUID();
    final AuditWriter.Unit own = new AuditWriter.Unit(UUID.randomUUID(), "Original office");
    final AuditWriter.Unit other = new AuditWriter.Unit(UUID.randomUUID(), "Other office");

    Fixture() {
      var source = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
      Flyway.configure().dataSource(source).load().migrate();
      jdbc = new JdbcTemplate(source);
      transaction = new TransactionTemplate(new DataSourceTransactionManager(source));
      writer = new AuditWriter(jdbc);
      reader = new AuditReader(jdbc, new AuthorizationGuard(jdbc));
      jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE' WHERE id=1");
      jdbc.update(
          "INSERT INTO organizational_units(id,name) VALUES (?,?),(?,?)",
          own.id(),
          own.name(),
          other.id(),
          other.name());
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES (?,'auditor','Auditor'),(?,'staff','Staff'),(?,'restricted','Restricted')",
          auditRole,
          targetRole,
          restrictedRole);
      jdbc.update(
          "INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key='audit.read'",
          auditRole);
      jdbc.update(
          "INSERT INTO role_operation_targets VALUES (?,'user.read',?)", auditRole, targetRole);
      user(auditor, auditRole, "auditor");
      user(target, targetRole, "target");
      user(restrictedTarget, restrictedRole, "restricted");
      jdbc.update(
          """
          INSERT INTO users(id,username,display_name,password_hash,account_status,must_change_password,principal_kind)
          VALUES (?,'system','System','unused','ACTIVE',false,'SUPER_USER')
          """,
          system);
      jdbc.update(
          "INSERT INTO workflows(id,name,mode) VALUES (?,'First','OPEN'),(?,'Second','OPEN')",
          workflow,
          secondWorkflow);
      jdbc.update("INSERT INTO user_workflow_scopes VALUES (?,'SELECTED_WORKFLOWS')", auditor);
      jdbc.update(
          "INSERT INTO user_workflow_scope_items(user_id,workflow_id) VALUES (?,?)",
          auditor,
          workflow);
    }

    void user(UUID id, UUID role, String username) {
      jdbc.update(
          """
          INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
          VALUES (?,?,?,?,'Auditor snapshot','unused','ACTIVE',false)
          """,
          id,
          role,
          own.id(),
          username);
    }

    UUID event(
        String action, String kind, UUID targetId, String context, List<AuditWriter.Unit> units) {
      UUID id = UUID.randomUUID();
      tx(
          () -> {
            writer.append(
                id,
                auditor,
                false,
                action,
                kind,
                targetId,
                null,
                writer.actorSnapshot(auditor),
                context,
                units);
            return null;
          });
      return id;
    }

    Set<UUID> ids() {
      return tx(() -> reader.list(auditor, 0, ALL, 0, 100)).items().stream()
          .map(AuditReader.Event::id)
          .collect(Collectors.toSet());
    }

    <T> T tx(Supplier<T> action) {
      return transaction.execute(s -> action.get());
    }
  }
}
