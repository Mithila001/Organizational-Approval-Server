package com.oas.server.media;

import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class MediaStaging {
  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(MediaStaging.class);

  private final MediaFiles files;
  private final FoundationProperties.Limits limits;
  private final ScannerConnection scanner;
  private final TransactionTemplate transactions;
  private final HashMap<UUID, Integer> requests = new HashMap<>();
  private final java.util.Set<UUID> processing = new java.util.HashSet<>();
  private long windowStarted = System.nanoTime();
  private int globalRequests;

  public MediaStaging(
      MediaFiles files,
      FoundationProperties properties,
      ScannerConnection scanner,
      PlatformTransactionManager manager) {
    this.files = files;
    this.limits = properties.limits();
    this.scanner = scanner;
    this.transactions = new TransactionTemplate(manager);
  }

  public MediaFiles.Upload upload(
      UUID actor, UUID letterId, Supplier<MultipartFile> request, Runnable recheckLockedEditor) {
    return upload(actor, letterId, request, recheckLockedEditor, id -> {});
  }

  public MediaFiles.Upload upload(
      UUID actor,
      UUID letterId,
      Supplier<MultipartFile> request,
      Runnable recheckLockedEditor,
      java.util.function.Consumer<UUID> afterReserve) {
    return process(actor, letterId, false, request, recheckLockedEditor, afterReserve, id -> {});
  }

  /** Publishes a private profile image through the same validated storage pipeline. */
  public MediaFiles.Upload uploadProfile(
      UUID actor,
      UUID profileUser,
      Supplier<MultipartFile> request,
      Runnable recheckLockedEditor,
      java.util.function.Consumer<UUID> afterPromote) {
    return process(actor, profileUser, true, request, recheckLockedEditor, id -> {}, afterPromote);
  }

  private MediaFiles.Upload process(
      UUID actor,
      UUID target,
      boolean profile,
      Supplier<MultipartFile> request,
      Runnable recheckLockedEditor,
      java.util.function.Consumer<UUID> afterReserve,
      java.util.function.Consumer<UUID> afterPromote) {
    if (TransactionSynchronizationManager.isActualTransactionActive())
      throw new IllegalStateException("Upload must run outside a transaction");
    admit(actor);
    UUID id = UUID.randomUUID();
    boolean reserved = false;
    try {
      transactions.executeWithoutResult(
          status -> {
            recheckLockedEditor.run();
            files.begin(id);
          });
      files.requireSpace(
          files.root(),
          profile ? limits.imageBytes() : Math.max(limits.imageBytes(), limits.pdfBytes()));
      MultipartFile part = request.get();
      long expectedSize = part == null ? 0 : part.getSize();
      if (expectedSize <= 0) {
        LOG.info("Media validation rejected [reason=EMPTY_MULTIPART_FILE]");
        throw MediaProblem.invalid();
      }
      Path temp = files.temp(id);
      var digest = sha256();
      MediaValidation.Kind kind;
      long total;
      try (var source = part.getInputStream()) {
        byte[] header = source.readNBytes(8);
        try {
          kind = MediaValidation.detect(header, part.getContentType());
        } catch (MediaProblem problem) {
          if (profile && problem.code.equals("UNSUPPORTED_MEDIA_TYPE")) throw unsupportedPhoto();
          throw problem;
        }
        if (profile && kind == MediaValidation.Kind.PDF) throw unsupportedPhoto();
        long max = kind == MediaValidation.Kind.PDF ? limits.pdfBytes() : limits.imageBytes();
        if (expectedSize > max || header.length > max) throw MediaProblem.tooLarge();
        String name = displayName(part.getOriginalFilename(), kind);
        transactions.executeWithoutResult(
            status -> {
              recheckLockedEditor.run();
              if (profile) files.reserveProfile(id, actor, target, name, kind);
              else files.reserve(id, actor, target, name, kind);
              afterReserve.accept(id);
            });
        reserved = true;

        total = header.length;
        try (var output =
            Files.newOutputStream(
                temp,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)) {
          output.write(header);
          digest.update(header);
          byte[] buffer = new byte[8192];
          for (int size; (size = source.read(buffer)) != -1; ) {
            if (size > max - total) throw MediaProblem.tooLarge();
            files.requireSpace(temp.getParent(), size);
            output.write(buffer, 0, size);
            digest.update(buffer, 0, size);
            total += size;
          }
        }
      }
      if (total != expectedSize) {
        LOG.info("Media validation rejected [reason=MULTIPART_SIZE_MISMATCH]");
        throw MediaProblem.invalid();
      }
      try (var channel =
          java.nio.channels.FileChannel.open(
              temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
        channel.force(true);
      }
      var dimensions = MediaValidation.validate(temp, kind);
      var scan = scanner.scan(temp);
      switch (scan.verdict()) {
        case UNAVAILABLE ->
            throw scan.failure() == null
                ? MediaProblem.unavailable()
                : MediaProblem.unavailable(scan.failure());
        case STORAGE_UNAVAILABLE -> throw MediaProblem.storageUnavailable(scan.failure());
        case INFECTED -> throw new MediaProblem(MediaErrorDefinitions.MALWARE_DETECTED);
        case DISABLED, CLEAN -> {}
      }
      var bytes =
          new MediaFiles.Stored(total, HexFormat.of().formatHex(digest.digest()), dimensions);
      return transactions.execute(
          status -> {
            recheckLockedEditor.run();
            var uploaded =
                profile
                    ? files.promoteProfile(id, actor, target, bytes)
                    : files.promote(id, actor, target, bytes);
            afterPromote.accept(id);
            return uploaded;
          });
    } catch (IOException e) {
      MediaProblem error = MediaProblem.storageUnavailable(e);
      if (reserved) failed(id, error);
      throw error;
    } catch (RuntimeException error) {
      if (reserved) failed(id, error);
      throw error;
    } finally {
      files.end(id);
      release(actor);
    }
  }

  private void failed(UUID id, RuntimeException original) {
    try {
      String code =
          original instanceof MediaProblem problem
              ? problem.code
              : original.getClass().getSimpleName();
      files.fail(id, code, original);
    } catch (RuntimeException failure) {
      original.addSuppressed(failure); // The STAGING reservation still gives cleanup a deadline.
    }
  }

  private static MediaProblem unsupportedPhoto() {
    return new MediaProblem(MediaErrorDefinitions.PHOTO_UNSUPPORTED);
  }

  private synchronized void admit(UUID actor) {
    long now = System.nanoTime();
    if (now - windowStarted >= java.util.concurrent.TimeUnit.MINUTES.toNanos(1)) {
      requests.clear();
      globalRequests = 0;
      windowStarted = now;
    }
    if (globalRequests >= 60
        || requests.getOrDefault(actor, 0) >= 6
        || processing.size() >= 2
        || processing.contains(actor)) throw new MediaProblem(MediaErrorDefinitions.RATE_LIMITED);
    processing.add(actor);
    requests.merge(actor, 1, Integer::sum);
    globalRequests++;
  }

  private synchronized void release(UUID actor) {
    processing.remove(actor);
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  static String displayName(String filename, MediaValidation.Kind kind) {
    String name = filename == null ? "" : filename;
    name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    name = name.replaceAll("[^a-zA-Z0-9 _.-]", "_").strip();
    return name.isBlank() || name.equals(".") || name.equals("..")
        ? "attachment." + kind.name().toLowerCase(java.util.Locale.ROOT)
        : name.substring(0, Math.min(120, name.length()));
  }
}
