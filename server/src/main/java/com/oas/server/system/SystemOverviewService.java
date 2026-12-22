package com.oas.server.system;

import com.oas.server.common.AuthorizationGuard;
import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import com.oas.server.security.AccountAuthorityReader;
import com.oas.server.security.AuthorizationPolicy;
import com.oas.server.security.ProtectedOperation;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemOverviewService {
  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewMetric")
  public record Metric<T>(T value, String status, String reason) {
    static <T> Metric<T> available(T value) {
      return new Metric<>(value, "AVAILABLE", null);
    }

    static <T> Metric<T> unavailable(String reason) {
      return new Metric<>(null, "UNAVAILABLE", reason);
    }
  }

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewRuntime")
  public record Runtime(
      String environment,
      Metric<String> applicationVersion,
      Instant startedAt,
      String setupState,
      String organizationName,
      boolean demoDesignation) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewReadiness")
  public record Readiness(String database, String media, String scanner) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewLimits")
  public record Limits(
      long imageBytes,
      long pdfBytes,
      int attachments,
      long aggregateBytes,
      long accessTokenSeconds,
      long refreshIdleSeconds,
      long refreshAbsoluteSeconds,
      long minimumFreeBytes) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewCounts")
  public record Counts(
      long ordinaryAccounts,
      long activeAccounts,
      long units,
      long roles,
      long workflows,
      long letters) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewStorage")
  public record Storage(
      Metric<Long> usableBytes,
      Metric<Long> totalBytes,
      Metric<Long> usedBytes,
      Metric<Long> databaseBytes) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewActivity")
  public record Activity(
      long requests,
      long successful,
      long clientErrors,
      long serverErrors,
      Metric<Double> averageMillis,
      Metric<Long> warnings,
      Metric<Long> errors) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewResources")
  public record Resources(
      long uptimeSeconds, long heapUsedBytes, long heapMaxBytes, Metric<Double> processCpu) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverviewBackup")
  public record Backup(String state, Metric<Instant> lastAutomaticAt, Metric<Boolean> overdue) {}

  @io.swagger.v3.oas.annotations.media.Schema(name = "SystemOverview")
  public record Overview(
      Runtime runtime,
      Readiness readiness,
      Limits limits,
      Metric<Counts> counts,
      Storage storage,
      Metric<Instant> lastBackupAt,
      Instant metricsAsOf,
      Activity activity,
      Resources resources,
      Backup backup) {}

  private record Snapshot(
      Readiness readiness, Metric<Counts> counts, Storage storage, Instant measuredAt) {}

  private final JdbcTemplate jdbc;
  private final DataSource dataSource;
  private final AuthorizationGuard guard;
  private final AccountAuthorityReader accounts;
  private final FoundationProperties properties;
  private final ScannerConnection scanner;
  private final Environment environment;
  private final MeterRegistry meters;
  private volatile Snapshot cached;
  private volatile String cachedState;

  public SystemOverviewService(
      JdbcTemplate jdbc,
      DataSource dataSource,
      AuthorizationGuard guard,
      AccountAuthorityReader accounts,
      FoundationProperties properties,
      ScannerConnection scanner,
      Environment environment,
      MeterRegistry meters) {
    this.jdbc = jdbc;
    this.dataSource = dataSource;
    this.guard = guard;
    this.accounts = accounts;
    this.properties = properties;
    this.scanner = scanner;
    this.environment = environment;
    this.meters = meters;
  }

  @Transactional
  public Overview overview(UUID actor, int credentialVersion) {
    // Check current authority on every call, including cache hits.
    guard.acquire(false);
    var authority = accounts.read(actor);
    AuthorizationPolicy.requireProtected(authority, ProtectedOperation.SETUP);
    if (authority.mustChangePassword() || authority.credentialVersion() != credentialVersion)
      throw new com.oas.server.common.ForbiddenOperation();
    Runtime runtime;
    try {
      runtime =
          jdbc.queryForObject(
              "SELECT setup_state,organization_name,demo_designation FROM organization_settings WHERE id=1",
              (rs, n) ->
                  new Runtime(
                      runtimeEnvironment(),
                      applicationVersion(),
                      Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()),
                      rs.getString(1),
                      rs.getString(2),
                      rs.getBoolean(3)));
    } catch (org.springframework.dao.EmptyResultDataAccessException missing) {
      throw new IllegalStateException("Organization settings are unavailable", missing);
    }
    Snapshot snapshot = snapshot(runtime.setupState());
    var limits = properties.limits();
    var jwt = properties.jwt();
    var backup = backup();
    return new Overview(
        runtime,
        snapshot.readiness(),
        new Limits(
            limits.imageBytes(),
            limits.pdfBytes(),
            limits.attachments(),
            limits.aggregateBytes(),
            jwt.accessLifetime().toSeconds(),
            jwt.refreshIdle().toSeconds(),
            jwt.refreshAbsolute().toSeconds(),
            properties.storage().minimumFreeBytes()),
        snapshot.counts(),
        snapshot.storage(),
        backup.lastSuccess(),
        snapshot.measuredAt(),
        activity(),
        resources(),
        new Backup(backup.state(), backup.lastAutomatic(), Metric.unavailable("SCHEDULE_UNKNOWN")));
  }

  private record BackupStatus(
      String state, Metric<Instant> lastSuccess, Metric<Instant> lastAutomatic) {}

  private BackupStatus backup() {
    var unavailable = Metric.<Instant>unavailable("BACKUP_STATUS_UNAVAILABLE");
    String configured = environment.getProperty("OAS_BACKUP_STATUS_FILE", "");
    if (configured.isBlank()) return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
    try {
      var path = java.nio.file.Path.of(configured).toAbsolutePath().normalize();
      if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 4096)
        return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
      byte[] input;
      try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
        input = stream.readNBytes(4097);
      }
      if (input.length > 4096) return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
      var root = tools.jackson.databind.json.JsonMapper.builder().build().readTree(input);
      if (!runtimeEnvironment().equals(root.path("environment").asText())
          || !Set.of("SUCCESS", "FAILED", "RUNNING").contains(root.path("state").asText()))
        return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
      Instant last =
          root.path("lastSuccess").isTextual()
              ? Instant.parse(root.path("lastSuccess").asText())
              : null;
      Instant automatic =
          root.path("lastAutomatic").isTextual()
              ? Instant.parse(root.path("lastAutomatic").asText())
              : null;
      Instant updated = Instant.parse(root.path("updatedAt").asText());
      if (updated.isAfter(Instant.now())
          || (last != null && last.isAfter(updated))
          || (automatic != null && (last == null || automatic.isAfter(last))))
        return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
      return new BackupStatus(
          root.path("state").asText(),
          last == null ? unavailable : Metric.available(last),
          automatic == null ? unavailable : Metric.available(automatic));
    } catch (Exception invalid) {
      return new BackupStatus("UNAVAILABLE", unavailable, unavailable);
    }
  }

  private Activity activity() {
    long requests = 0, success = 0, client = 0, server = 0;
    double elapsed = 0;
    for (Timer timer : meters.find("oas.api.requests").timers()) {
      String status = timer.getId().getTag("status");
      if (status == null || !status.matches("[1-5]xx")) continue;
      long count = timer.count();
      requests += count;
      elapsed += timer.totalTime(TimeUnit.MILLISECONDS);
      if (status.startsWith("2")) success += count;
      if (status.startsWith("4")) client += count;
      if (status.startsWith("5")) server += count;
    }
    return new Activity(
        requests,
        success,
        client,
        server,
        requests == 0 ? Metric.unavailable("NO_REQUESTS") : Metric.available(elapsed / requests),
        logCount("warn"),
        logCount("error"));
  }

  private Metric<Long> logCount(String level) {
    var counters = meters.find("logback.events").tag("level", level).counters();
    if (counters.isEmpty()) return Metric.unavailable("LOG_METRICS_UNAVAILABLE");
    return Metric.available(
        (long) counters.stream().mapToDouble(io.micrometer.core.instrument.Counter::count).sum());
  }

  private Resources resources() {
    var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
    var os = ManagementFactory.getOperatingSystemMXBean();
    double cpu =
        os instanceof com.sun.management.OperatingSystemMXBean process
            ? process.getProcessCpuLoad()
            : -1;
    return new Resources(
        ManagementFactory.getRuntimeMXBean().getUptime() / 1000,
        heap.getUsed(),
        heap.getMax(),
        cpu < 0 ? Metric.unavailable("CPU_UNAVAILABLE") : Metric.available(cpu));
  }

  private synchronized Snapshot snapshot(String state) {
    Instant now = Instant.now();
    if (cached != null
        && state.equals(cachedState)
        && cached.measuredAt().plusSeconds(30).isAfter(now)) return cached;
    String database = "UNAVAILABLE";
    Metric<Counts> counts = Metric.unavailable("DATABASE_QUERY_UNAVAILABLE");
    Metric<Long> databaseBytes = Metric.unavailable("DATABASE_SIZE_UNAVAILABLE");
    // A separate read-only connection keeps a timed-out diagnostic from aborting authorization's
    // transaction. Each fixed query has a timeout and the result is cached for thirty seconds.
    try (var connection = dataSource.getConnection()) {
      connection.setReadOnly(true);
      if (connection.isValid(2)) {
        database = "UP";
        try (var statement = connection.createStatement()) {
          statement.setQueryTimeout(3);
          try (var rows =
              statement.executeQuery(
                  """
              SELECT (SELECT count(*) FROM users WHERE principal_kind='ORDINARY'),
                (SELECT count(*) FROM live_accounts l JOIN users u ON u.id=l.id WHERE u.principal_kind='ORDINARY'),
                (SELECT count(*) FROM organizational_units),
                (SELECT count(*) FROM roles WHERE role_key<>'super_user'),
                (SELECT count(*) FROM workflows),(SELECT count(*) FROM letters)
              """)) {
            if (rows.next())
              counts =
                  Metric.available(
                      new Counts(
                          rows.getLong(1),
                          rows.getLong(2),
                          rows.getLong(3),
                          rows.getLong(4),
                          rows.getLong(5),
                          rows.getLong(6)));
          }
          try (var rows = statement.executeQuery("SELECT pg_database_size(current_database())")) {
            if (rows.next()) databaseBytes = Metric.available(rows.getLong(1));
          }
        }
      }
    } catch (Exception unavailable) {
      org.slf4j.LoggerFactory.getLogger(SystemOverviewService.class)
          .debug("Database overview unavailable, cause={}", unavailable.getClass().getName());
    }
    String media = "UNAVAILABLE";
    Metric<Long> usableBytes = Metric.unavailable("MEDIA_STORAGE_UNAVAILABLE");
    Metric<Long> totalBytes = Metric.unavailable("MEDIA_STORAGE_UNAVAILABLE");
    Metric<Long> usedBytes = Metric.unavailable("MEDIA_STORAGE_UNAVAILABLE");
    try {
      var root = properties.storage().mediaRoot().toAbsolutePath().normalize();
      if (Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) && root.equals(root.toRealPath())) {
        var store = Files.getFileStore(root);
        long usable = store.getUsableSpace();
        usableBytes = Metric.available(usable);
        totalBytes = Metric.available(store.getTotalSpace());
        usedBytes = Metric.available(store.getTotalSpace() - store.getUnallocatedSpace());
        boolean writable = true;
        for (String area :
            java.util.List.of("incoming", "quarantine", "ready/images", "ready/documents")) {
          var directory = root.resolve(area);
          writable &=
              Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                  && directory.equals(directory.toRealPath())
                  && Files.isReadable(directory)
                  && Files.isWritable(directory);
        }
        media = writable && usable >= properties.storage().minimumFreeBytes() ? "UP" : "DOWN";
      }
    } catch (Exception unavailable) {
      org.slf4j.LoggerFactory.getLogger(SystemOverviewService.class)
          .debug("Media overview unavailable, cause={}", unavailable.getClass().getName());
    }
    String scannerState = scanner.enabled() ? scanner.ready() ? "UP" : "DOWN" : "DISABLED";
    cached =
        new Snapshot(
            new Readiness(database, media, scannerState),
            counts,
            new Storage(usableBytes, totalBytes, usedBytes, databaseBytes),
            now);
    cachedState = state;
    return cached;
  }

  String runtimeEnvironment() {
    var selected =
        Arrays.stream(environment.getActiveProfiles())
            .filter(Set.of("dev", "demo", "prod")::contains)
            .toList();
    return selected.size() == 1 ? selected.getFirst() : "UNKNOWN";
  }

  private Metric<String> applicationVersion() {
    String value = getClass().getPackage().getImplementationVersion();
    return value == null || value.isBlank()
        ? Metric.unavailable("BUILD_VERSION_UNAVAILABLE")
        : Metric.available(value);
  }
}
