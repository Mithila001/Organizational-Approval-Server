package com.oas.server;

import static com.oas.server.workflow.definition.WorkflowGraph.Action.*;
import static com.oas.server.workflow.definition.WorkflowGraph.Type.*;
import static org.junit.jupiter.api.Assertions.*;

import com.oas.server.workflow.definition.WorkflowDefinitions;
import com.oas.server.workflow.definition.WorkflowGraph.*;
import com.oas.server.workflow.execution.GraphDelivery;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A real HTTP journey through the actual filter chain, controllers, services and PostgreSQL. */
@Testcontainers
class BackendAcceptanceIT {
  @Container static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:18.4");
  private static final JsonMapper JSON = new JsonMapper();
  private static final String PASSWORD = "Disposable-httpfixture-only-123";
  private int port;

  @Test
  void ordinaryJourneyAndCurrentSecurityRemainConsistentAcrossHttp(@TempDir Path root)
      throws Exception {
    var generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    var keys = generator.generateKeyPair();
    writeKey(root.resolve("private.pem"), "PRIVATE KEY", keys.getPrivate().getEncoded());
    writeKey(root.resolve("public.pem"), "PUBLIC KEY", keys.getPublic().getEncoded());
    try (var app =
        SpringApplication.run(
            ServerApplication.class,
            "--spring.profiles.active=dev",
            "--server.address=127.0.0.1",
            "--server.port=0",
            "--spring.datasource.url=" + DATABASE.getJdbcUrl(),
            "--spring.datasource.username=" + DATABASE.getUsername(),
            "--spring.datasource.password=" + DATABASE.getPassword(),
            "--oas.scanner.enabled=false",
            "--oas.storage.media-root=" + root.resolve("media"),
            "--OAS_LOG_ROOT=" + root.resolve("logs"),
            "--logging.file.name=",
            "--oas.jwt.enabled=true",
            "--oas.jwt.issuer=acceptance",
            "--oas.jwt.audience=acceptance",
            "--oas.jwt.private-key=" + root.resolve("private.pem"),
            "--oas.jwt.public-key=" + root.resolve("public.pem"),
            "--OAS_BOOTSTRAP_ENABLED=true",
            "--OAS_BOOTSTRAP_USERNAME=httpoperator",
            "--OAS_BOOTSTRAP_DISPLAY_NAME=HTTP operator",
            "--OAS_BOOTSTRAP_PASSWORD=" + PASSWORD,
            "--oas.workflow.delivery-delay=PT24H",
            "--oas.media.cleanup-delay=PT24H")) {
      port = app.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
      var jdbc = app.getBean(JdbcTemplate.class);
      var operator = new Session();
      problem(operator.request("GET", "/v3/api-docs", null), 401, "AUTH_REQUIRED");
      problem(operator.request("POST", "/api/v1/auth/logout", null), 403, "FORBIDDEN");
      operator.login("httpoperator", PASSWORD);
      String old = operator.token;
      problem(
          operator.request("GET", "/api/v1/system/setup", null), 403, "PASSWORD_CHANGE_REQUIRED");
      expect(operator.request("GET", "/api/v1/auth/me", null), 200);
      expect(
          operator.request(
              "POST",
              "/api/v1/auth/change-password",
              Map.of("currentPassword", PASSWORD, "newPassword", PASSWORD + "-changed")),
          204);
      problem(operator.request("GET", "/api/v1/auth/me", null), 401, "AUTH_REQUIRED");
      operator.login("httpoperator", PASSWORD + "-changed");
      assertNotEquals(old, operator.token);
      expect(operator.request("GET", "/api/v1/system/setup/readiness", null), 200);
      expect(operator.request("GET", "/api/v1/system/overview", null), 200);
      problem(
          operator.request("GET", "/api/v1/users?search=" + "x".repeat(251), null),
          400,
          "INVALID_REQUEST");

      UUID unit = UUID.randomUUID(), role = UUID.randomUUID();
      jdbc.update("INSERT INTO organizational_units(id,name) VALUES(?,'HTTP office')", unit);
      jdbc.update(
          "INSERT INTO roles(id,role_key,display_name) VALUES(?,'http_staff','HTTP staff')", role);
      jdbc.update(
          """
          INSERT INTO role_grants SELECT ?,id FROM permissions WHERE permission_key IN
            ('workflow.create','workflow.edit_draft','workflow.publish','workflow.staffing_manage','letter.read',
             'letter.create','letter.submit','letter.edit','letter.verify','letter.approve','letter.acknowledge')
          """,
          role);
      UUID creator = account(jdbc, role, unit, "httpcreator");
      UUID reviewer = account(jdbc, role, unit, "httpreviewer");
      UUID approver = account(jdbc, role, unit, "httpapprover");
      UUID recipient = account(jdbc, role, unit, "httprecipient");
      UUID unrelatedId = account(jdbc, role, unit, "httpunrelated");
      jdbc.update("INSERT INTO user_workflow_scopes VALUES(?,'ALL_WORKFLOWS')", creator);
      jdbc.update(
          """
          INSERT INTO user_permission_overrides(user_id,permission_id,effect)
            SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.read'
          """,
          recipient);
      var author = new Session();
      // Ordinary credentials remain unusable before setup is finalized.
      problem(author.loginResponse("httpcreator", PASSWORD), 401, "AUTH_REQUIRED");
      jdbc.update(
          "UPDATE organization_settings SET setup_state='ACTIVE',organization_name='HTTP fixture'");
      author.login("httpcreator", PASSWORD);
      var review = new Session();
      review.login("httpreviewer", PASSWORD);
      var approve = new Session();
      approve.login("httpapprover", PASSWORD);
      var receive = new Session();
      receive.login("httprecipient", PASSWORD);
      var unrelated = new Session();
      unrelated.login("httpunrelated", PASSWORD);

      profileHttpChecks(operator, author, unrelated, creator, unrelatedId, jdbc);

      var definitions = app.getBean(WorkflowDefinitions.class);
      var workflow = definitions.create(creator, "HTTP acceptance");
      String staffingPath =
          "/api/v1/workflows/"
              + workflow.workflowId()
              + "/versions/"
              + workflow.versionId()
              + "/staffing";
      assertEquals(
          1,
          expect(author.request("GET", staffingPath + "/roles?search=HTTP", null), 200)
              .get("totalItems")
              .asInt());
      String choices =
          staffingPath
              + "/choices?roleId="
              + role
              + "&type=ENTRY&actions=SUBMIT&search=httpcreator";
      assertEquals(1, expect(author.request("GET", choices, null), 200).get("totalItems").asInt());
      assertEquals(
          0,
          expect(
                  author.request(
                      "GET",
                      staffingPath
                          + "/choices?roleId="
                          + role
                          + "&type=ENTRY&actions=SUBMIT&search=httprecipient",
                      null),
                  200)
              .get("totalItems")
              .asInt());
      problem(unrelated.request("GET", choices, null), 403, "FORBIDDEN");
      var nodes =
          List.of(
              node("entry", ENTRY, role, Set.of(SUBMIT), false, creator),
              node("review", HUMAN, role, Set.of(VERIFY), true, reviewer),
              node("approve", HUMAN, role, Set.of(APPROVE), false, approver),
              node("end", END, null, Set.of(), false),
              new WorkflowDefinitions.Node(
                  new Checkpoint("notice", WORKFLOW_NOTIFICATION, Set.of(), 100),
                  "Acknowledge receipt",
                  null,
                  false,
                  null,
                  WorkflowDefinitions.AcknowledgementMode.PERSONAL,
                  "{\"accountIds\":[\"" + recipient + "\"]}",
                  Set.of()));
      definitions.replaceDraft(
          creator,
          workflow.workflowId(),
          workflow.versionId(),
          0,
          new WorkflowDefinitions.Definition(
              nodes,
              List.of(
                  edge("submit", "entry", "review", SUBMIT),
                  edge("verified", "review", "approve", VERIFY),
                  edge("approved", "approve", "end", APPROVE),
                  edge("notification", "approve", "notice", APPROVE)),
              List.of(
                  primary("entry", SUBMIT, "submit"),
                  primary("review", VERIFY, "verified"),
                  primary("approve", APPROVE, "approved")),
              WorkflowDefinitions.HistoryPolicy.PARTICIPANT_REVISIONS,
              WorkflowDefinitions.ResubmissionPolicy.CURRENT),
          null);
      definitions.publish(creator, workflow.workflowId(), workflow.versionId(), 0, 1, null);
      UUID entryCheckpoint =
          jdbc.queryForObject(
              "SELECT id FROM workflow_checkpoints WHERE version_id=? AND client_key='entry'",
              UUID.class,
              workflow.versionId());
      assertEquals(
          1,
          expect(
                  author.request(
                      "GET",
                      staffingPath
                          + "/choices?checkpointId="
                          + entryCheckpoint
                          + "&type=PASSIVE_DELIVERY&search=httpcreator",
                      null),
                  200)
              .get("totalItems")
              .asInt());
      String workspace = "?workflowId=" + workflow.workflowId();
      expect(author.request("GET", "/api/v1/me/workspaces", null), 200);
      problem(author.request("GET", "/api/v1/me/work-queue", null), 400, "INVALID_REQUEST");
      JsonNode draft =
          expect(
              author.request(
                  "POST",
                  "/api/v1/letters",
                  Map.of(
                      "workflowId",
                      workflow.workflowId(),
                      "title",
                      "Private original",
                      "body",
                      "Original body")),
              201);
      String letter = "/api/v1/letters/" + draft.get("id").asString();
      var upload = expect(author.uploadPng(letter + "/uploads"), 201);
      assertEquals("READY", upload.get("state").asString());
      expect(
          author.request("DELETE", letter + "/uploads/" + upload.get("id").asString(), null), 204);
      assertEquals(
          1,
          expect(author.request("GET", "/api/v1/me/work-queue/counts" + workspace, null), 200)
              .get("drafts")
              .asInt());
      problem(unrelated.request("GET", letter, null), 404, "RESOURCE_NOT_FOUND");
      problem(operator.request("GET", letter, null), 404, "RESOURCE_NOT_FOUND");
      problem(author.request("POST", letter + "/submit", Map.of()), 400, "INVALID_REQUEST");
      var submitted =
          expect(author.request("POST", letter + "/submit", Map.of("expectedVersion", 0)), 200);
      assertEquals(
          1,
          expect(review.request("GET", "/api/v1/me/work-queue" + workspace, null), 200)
              .get("totalItems")
              .asInt());
      var verified =
          expect(
              review.request(
                  "POST",
                  letter + "/actions",
                  Map.of(
                      "taskId",
                      submitted.get("taskId").asString(),
                      "expectedRevisionId",
                      submitted.get("revisionId").asString(),
                      "action",
                      "VERIFY",
                      "content",
                      Map.of(
                          "title",
                          "Verified private title",
                          "body",
                          "Reviewed body",
                          "attachmentIds",
                          List.of()))),
              200);
      assertNotEquals(
          submitted.get("revisionId").asString(), verified.get("revisionId").asString());
      problem(
          review.request(
              "POST",
              letter + "/actions",
              Map.of(
                  "taskId",
                  submitted.get("taskId").asString(),
                  "expectedRevisionId",
                  submitted.get("revisionId").asString(),
                  "action",
                  "VERIFY")),
          409,
          "TASK_ALREADY_COMPLETED");
      var finalReceipt =
          expect(
              approve.request(
                  "POST",
                  letter + "/actions",
                  Map.of(
                      "taskId",
                      verified.get("taskId").asString(),
                      "expectedRevisionId",
                      verified.get("revisionId").asString(),
                      "action",
                      "APPROVE")),
              200);
      assertEquals("APPROVED", finalReceipt.get("state").asString());
      app.getBean(GraphDelivery.class).deliverPending();
      var ackQueue = expect(receive.request("GET", "/api/v1/me/work-queue" + workspace, null), 200);
      assertEquals(1, ackQueue.get("totalItems").asInt());
      JsonNode acknowledgement = ackQueue.get("items").get(0);
      assertEquals("ACKNOWLEDGEMENT", acknowledgement.get("kind").asString());
      assertTrue(acknowledgement.path("letterId").isNull());
      assertTrue(acknowledgement.path("title").isNull());
      assertEquals(
          0,
          expect(
                  receive.request(
                      "GET", "/api/v1/me/work-queue" + workspace + "&search=Verified", null),
                  200)
              .get("totalItems")
              .asInt());
      String complete =
          "/api/v1/delivery-acknowledgements/" + acknowledgement.get("id").asString() + "/complete";
      expect(receive.request("POST", complete, Map.of()), 204);
      expect(receive.request("POST", complete, Map.of()), 204);
      assertEquals(
          0,
          expect(receive.request("GET", "/api/v1/me/work-queue/counts" + workspace, null), 200)
              .get("total")
              .asInt());
      assertTrue(
          expect(author.request("GET", letter + "/history", null), 200).get("totalItems").asInt()
              > 0);
      problem(
          unrelated.request("GET", letter + "/attachments/" + UUID.randomUUID(), null),
          404,
          "RESOURCE_NOT_FOUND");

      // An existing JWT must immediately lose content access when current permissions change.
      jdbc.update(
          """
          INSERT INTO user_permission_overrides(user_id,permission_id,effect)
          SELECT ?,id,'DENY' FROM permissions WHERE permission_key='letter.read'
          """,
          creator);
      problem(author.request("GET", letter, null), 404, "RESOURCE_NOT_FOUND");
      waitingCredentialRevocation(
          review,
          reviewer,
          jdbc,
          app.getBean(org.springframework.transaction.PlatformTransactionManager.class),
          app.getBean(com.oas.server.common.AuthorizationGuard.class));
      problem(review.request("GET", "/api/v1/auth/me", null), 401, "AUTH_REQUIRED");
      jdbc.update("UPDATE organization_settings SET setup_state='RESET_FAILED'");
      problem(operator.request("GET", "/api/v1/system/overview", null), 503, "MAINTENANCE_MODE");
      expect(operator.request("GET", "/api/v1/auth/me", null), 200);
      expect(operator.request("GET", "/api/v1/system/factory-reset/status", null), 200);
      problem(approve.request("GET", "/api/v1/auth/me", null), 401, "AUTH_REQUIRED");
      jdbc.update("UPDATE organization_settings SET setup_state='ACTIVE'");
      operator.assertRefreshReplayRevokesFamily();
      resetRecoveryHttpCheck(operator, root, jdbc);
    }
  }

  private void waitingCredentialRevocation(
      Session reviewer,
      UUID reviewerId,
      JdbcTemplate jdbc,
      org.springframework.transaction.PlatformTransactionManager manager,
      com.oas.server.common.AuthorizationGuard guard)
      throws Exception {
    var writer = new org.springframework.transaction.support.TransactionTemplate(manager);
    var pending =
        new java.util.concurrent.atomic.AtomicReference<
            java.util.concurrent.Future<HttpResponse<String>>>();
    try (var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      writer.executeWithoutResult(
          status -> {
            guard.lock(true);
            jdbc.update(
                "UPDATE users SET credential_version=credential_version+1 WHERE id=?", reviewerId);
            pending.set(
                worker.submit(() -> reviewer.request("GET", "/api/v1/me/workspaces", null)));
            long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
            boolean waiting = false;
            while (System.nanoTime() < deadline) {
              waiting =
                  Boolean.TRUE.equals(
                      jdbc.queryForObject(
                          """
              SELECT EXISTS(SELECT 1 FROM pg_locks WHERE locktype='advisory' AND NOT granted
                AND database=(SELECT oid FROM pg_database WHERE datname=current_database())
                AND classid=1 AND objid=1416235205)
              """,
                          Boolean.class));
              if (waiting) break;
              java.util.concurrent.locks.LockSupport.parkNanos(Duration.ofMillis(10).toNanos());
            }
            assertTrue(
                waiting,
                "The HTTP workspace reader must wait behind the credential writer's guard");
          });
      // The filter admitted the old JWT before the writer committed. The guarded service must
      // read fresh authority after waiting, rather than retain a pre-wait REPEATABLE_READ snapshot.
      problem(pending.get().get(5, java.util.concurrent.TimeUnit.SECONDS), 403, "FORBIDDEN");
    }
  }

  private void resetRecoveryHttpCheck(Session operator, Path root, JdbcTemplate jdbc)
      throws Exception {
    operator.login("httpoperator", PASSWORD + "-changed");
    String reset = "/api/v1/system/factory-reset";
    var prepared =
        expect(
            operator.request("POST", reset + "/prepare", Map.of("password", PASSWORD + "-changed")),
            200);
    Path images = root.resolve("media/ready/images"), held = root.resolve("held-images");
    Files.move(images, held);
    JsonNode failed;
    try {
      failed =
          expect(
              operator.request(
                  "POST", reset, resetConfirmation(prepared, "Discard isolated fixture")),
              200);
      assertEquals("RESET_FAILED", failed.get("state").asString());
      assertEquals("MEDIA_CLEANUP_FAILED", failed.get("failureCode").asString());
      assertTrue(failed.get("requiresFreshLogin").asBoolean());
      problem(operator.request("GET", "/api/v1/auth/me", null), 401, "AUTH_REQUIRED");
      operator.login("httpoperator", PASSWORD + "-changed");
      problem(operator.request("GET", "/api/v1/system/overview", null), 503, "MAINTENANCE_MODE");
      var status = expect(operator.request("GET", reset + "/status", null), 200);
      assertEquals(failed.get("operationId").asString(), status.get("operationId").asString());
      assertEquals(
          0,
          jdbc.queryForObject(
              "SELECT count(*) FROM users WHERE principal_kind='ORDINARY'", Integer.class));
      assertEquals(
          0, jdbc.queryForObject("SELECT count(*) FROM user_profile_values", Integer.class));
    } finally {
      if (Files.exists(held)) Files.move(held, images);
    }
    var recovery =
        expect(
            operator.request(
                "POST",
                reset + "/resume-prepare",
                Map.of(
                    "password",
                    PASSWORD + "-changed",
                    "operationId",
                    failed.get("operationId").asString())),
            200);
    var completed =
        expect(
            operator.request(
                "POST", reset + "/resume", resetConfirmation(recovery, "Resume isolated fixture")),
            200);
    assertEquals("COMPLETED", completed.get("state").asString());
    assertEquals(failed.get("operationId").asString(), completed.get("operationId").asString());
    assertEquals(
        "INITIALIZING",
        expect(operator.request("GET", "/api/v1/system/setup", null), 200).get("state").asString());
    assertTrue(jdbc.queryForObject("SELECT count(*) FROM system_reset_events", Integer.class) >= 4);
  }

  private static Map<String, Object> resetConfirmation(JsonNode prepared, String reason) {
    return Map.of(
        "token",
        prepared.get("token").asString(),
        "confirmation",
        prepared.get("confirmation").asString(),
        "expectedVersion",
        prepared.get("expectedVersion").asLong(),
        "reason",
        reason);
  }

  private void profileHttpChecks(
      Session operator,
      Session employee,
      Session unrelated,
      UUID employeeId,
      UUID unrelatedId,
      JdbcTemplate jdbc)
      throws Exception {
    String fields = "/api/v1/system/profile-fields";
    var number =
        new com.oas.server.profile.ProfileFieldService.Definition(
            "http_exact_number",
            "Exact number",
            "",
            com.oas.server.profile.ProfileFieldService.Type.NUMBER,
            false,
            true,
            Set.of(),
            true,
            true,
            0,
            null,
            null,
            List.of());
    problem(employee.request("POST", fields, Map.of("definition", number)), 403, "FORBIDDEN");
    var created = expect(operator.request("POST", fields, Map.of("definition", number)), 201);
    String numberId = created.get("id").asString();
    expect(
        operator.request(
            "POST", fields + "/" + numberId + "/publish", Map.of("expectedVersion", 0)),
        200);
    String profile = "/api/v1/me/profile";
    assertEquals(1, expect(employee.request("GET", profile, null), 200).get("fields").size());
    var decimal = new java.math.BigDecimal("1234567890123456.12345678");
    var edited =
        employee.request(
            "PATCH",
            profile,
            Map.of("expectedVersion", 0, "profileValues", Map.of(numberId, decimal)));
    assertEquals(1, expect(edited, 200).get("version").asLong());
    assertTrue(
        edited.body().contains(decimal.toPlainString()),
        "The HTTP response must preserve all decimal digits");
    assertEquals(
        decimal.toPlainString(),
        jdbc.queryForObject(
            "SELECT value::text FROM user_profile_values WHERE user_id=? AND field_id=?",
            String.class,
            employeeId,
            UUID.fromString(numberId)));

    var managed =
        new com.oas.server.profile.ProfileFieldService.Definition(
            "http_managed",
            "Managed field",
            "",
            com.oas.server.profile.ProfileFieldService.Type.SHORT_TEXT,
            false,
            true,
            Set.of(),
            false,
            false,
            0,
            null,
            null,
            List.of());
    var hidden = expect(operator.request("POST", fields, Map.of("definition", managed)), 201);
    String hiddenId = hidden.get("id").asString();
    expect(
        operator.request(
            "POST", fields + "/" + hiddenId + "/publish", Map.of("expectedVersion", 0)),
        200);
    problem(
        employee.request(
            "PATCH",
            profile,
            Map.of("expectedVersion", 1, "profileValues", Map.of(hiddenId, "forbidden write"))),
        400,
        "INVALID_REQUEST");
    String target = "/api/v1/users/" + employeeId + "/profile";
    expect(
        operator.request(
            "PATCH",
            target,
            Map.of(
                "expectedVersion", 1, "profileValues", Map.of(hiddenId, "private managed value"))),
        200);
    var self = expect(employee.request("GET", profile, null), 200);
    assertEquals(1, self.get("fields").size());
    assertFalse(self.toString().contains("private managed value"));
    problem(unrelated.request("GET", target, null), 403, "FORBIDDEN");
    jdbc.update(
        """
        INSERT INTO user_permission_overrides(user_id,permission_id,effect)
        SELECT ?,id,'ALLOW' FROM permissions WHERE permission_key='user.read'
        """,
        unrelatedId);
    // Capability alone does not grant a target-role or unit scope.
    problem(unrelated.request("GET", target, null), 404, "RESOURCE_NOT_FOUND");
    problem(employee.request("PATCH", profile, Map.of("expectedVersion", 1)), 409, "STALE_VERSION");
    problem(employee.request("GET", profile + "/photo", null), 404, "RESOURCE_NOT_FOUND");
    expect(employee.uploadPng(profile + "/photo?expectedVersion=2"), 200);
    assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM user_profile_photos", Integer.class));
    assertEquals(3, expect(employee.request("GET", profile, null), 200).get("version").asLong());
  }

  private static UUID account(JdbcTemplate jdbc, UUID role, UUID unit, String username) {
    UUID id = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO users(id,role_id,unit_id,username,display_name,password_hash,account_status,must_change_password)
        VALUES(?,?,?,?,?,?,'ACTIVE',false)
        """,
        id,
        role,
        unit,
        username,
        username,
        Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(PASSWORD));
    return id;
  }

  private static WorkflowDefinitions.Node node(
      String key, Type type, UUID role, Set<Action> actions, boolean editing, UUID... users) {
    return new WorkflowDefinitions.Node(
        new Checkpoint(key, type, actions, 0), key, role, editing, null, null, null, Set.of(users));
  }

  private static Edge edge(String key, String from, String to, Action action) {
    return new Edge(key, from, to, Set.of(action.signal));
  }

  private static WorkflowDefinitions.Primary primary(String key, Action action, String edge) {
    return new WorkflowDefinitions.Primary(new RouteKey(key, action.signal), edge);
  }

  private static void writeKey(Path path, String label, byte[] bytes) throws Exception {
    Files.writeString(
        path,
        "-----BEGIN "
            + label
            + "-----\n"
            + Base64.getMimeEncoder(64, new byte[] {10}).encodeToString(bytes)
            + "\n-----END "
            + label
            + "-----\n");
  }

  private static JsonNode expect(HttpResponse<String> response, int status) {
    assertEquals(status, response.statusCode(), () -> response.body());
    return response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body());
  }

  private static void problem(HttpResponse<String> response, int status, String code) {
    var body = expect(response, status);
    assertTrue(
        response
            .headers()
            .firstValue("content-type")
            .orElse("")
            .startsWith("application/problem+json"));
    assertEquals(code, body.get("code").asString());
    assertEquals(status, body.get("status").asInt());
    assertFalse(body.get("requestId").asString().isBlank());
    assertFalse(body.has("trace"));
  }

  private class Session {
    final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    final HttpClient http =
        HttpClient.newBuilder()
            .cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    String token;

    HttpResponse<String> request(String method, String path, Object body) throws Exception {
      return request(method, path, body, null);
    }

    HttpResponse<String> request(String method, String path, Object body, String csrf)
        throws Exception {
      // JDK HttpCookie infers RFC2965/version 1 from Max-Age and quotes token values.
      // Browsers send RFC6265 cookies; keep the HTTP fixture's cookie wire format equivalent.
      cookies.getCookieStore().getCookies().forEach(cookie -> cookie.setVersion(0));
      var builder =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
              .timeout(Duration.ofSeconds(15))
              .header("Accept", "application/json");
      if (token != null) builder.header("Authorization", "Bearer " + token);
      if (csrf != null) builder.header("X-XSRF-TOKEN", csrf);
      var publisher =
          body == null
              ? HttpRequest.BodyPublishers.noBody()
              : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body));
      if (body != null) builder.header("Content-Type", "application/json");
      return http.send(
          builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> uploadPng(String path) throws Exception {
      String boundary = "acceptance-media-boundary";
      var body = new java.io.ByteArrayOutputStream();
      body.write(
          ("--"
                  + boundary
                  + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.png\"\r\n"
                  + "Content-Type: image/png\r\n\r\n")
              .getBytes(java.nio.charset.StandardCharsets.US_ASCII));
      var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
      javax.imageio.ImageIO.write(image, "png", body);
      body.write(
          ("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
      var request =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
              .timeout(Duration.ofSeconds(15))
              .header("Authorization", "Bearer " + token)
              .header("Content-Type", "multipart/form-data; boundary=" + boundary)
              .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
              .build();
      return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> loginResponse(String username, String password) throws Exception {
      token = null;
      String csrf = expect(request("GET", "/api/v1/auth/csrf", null), 200).get("token").asString();
      return request(
          "POST", "/api/v1/auth/login", Map.of("username", username, "password", password), csrf);
    }

    void login(String username, String password) throws Exception {
      var response = loginResponse(username, password);
      var body = expect(response, 200);
      token = body.get("accessToken").asString();
      assertFalse(body.has("refreshToken"));
      assertTrue(
          response.headers().allValues("set-cookie").stream()
              .anyMatch(
                  value ->
                      value.startsWith("oas_refresh=")
                          && value.contains("HttpOnly")
                          && value.contains("SameSite=Lax")));
    }

    void assertRefreshReplayRevokesFamily() throws Exception {
      String csrf = expect(request("GET", "/api/v1/auth/csrf", null), 200).get("token").asString();
      String oldRefresh = cookie("oas_refresh");
      String csrfCookie = cookie("XSRF-TOKEN");
      token = null;
      expect(request("POST", "/api/v1/auth/refresh", null, csrf), 200);
      assertNotEquals(oldRefresh, cookie("oas_refresh"));
      var replay =
          HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/auth/refresh"))
              .timeout(Duration.ofSeconds(15))
              .header("X-XSRF-TOKEN", csrf)
              .header("Cookie", "oas_refresh=" + oldRefresh + "; XSRF-TOKEN=" + csrfCookie)
              .POST(HttpRequest.BodyPublishers.noBody())
              .build();
      problem(
          HttpClient.newHttpClient().send(replay, HttpResponse.BodyHandlers.ofString()),
          401,
          "AUTH_REQUIRED");
      problem(request("POST", "/api/v1/auth/refresh", null, csrf), 401, "AUTH_REQUIRED");
    }

    String cookie(String name) {
      return cookies.getCookieStore().getCookies().stream()
          .filter(cookie -> cookie.getName().equals(name))
          .findFirst()
          .orElseThrow()
          .getValue();
    }
  }
}
