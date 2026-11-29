package com.oas.server.orchestration;

import com.oas.server.letter.LetterService.Actor;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LetterUploads {
  private final LetterLifecycle lifecycle;
  private final MediaFiles files;
  private final MediaStaging staging;
  private final TransactionTemplate transactions;

  public LetterUploads(
      LetterLifecycle lifecycle,
      MediaFiles files,
      MediaStaging staging,
      PlatformTransactionManager manager) {
    this.lifecycle = lifecycle;
    this.files = files;
    this.staging = staging;
    this.transactions = new TransactionTemplate(manager);
  }

  public MediaFiles.Upload upload(Actor actor, UUID letterId, Supplier<MultipartFile> request) {
    var editor = transactions.execute(status -> lifecycle.lockEditor(actor, letterId));
    return staging.upload(
        actor.id(),
        letterId,
        request,
        () -> {
          var current = lifecycle.lockEditor(actor, letterId);
          if (editor.equals(current)) return;
          String code =
              editor.draftVersion() != null
                  ? "STALE_VERSION"
                  : !Objects.equals(editor.stepId(), current.stepId())
                      ? "STALE_STEP"
                      : "STALE_REVISION";
          throw LetterLifecycle.conflict(code, "The editor context has changed.");
        });
  }

  public MediaFiles.Download preview(Actor actor, UUID letterId, UUID fileId) {
    return transactions.execute(status -> files.open(staged(actor, letterId, fileId), false));
  }

  public void cancel(Actor actor, UUID letterId, UUID fileId) {
    transactions.executeWithoutResult(
        status -> {
          staged(actor, letterId, fileId);
          files.cancel(fileId);
        });
  }

  private MediaFiles.File staged(Actor actor, UUID letterId, UUID fileId) {
    try {
      lifecycle.lockEditor(actor, letterId);
    } catch (SecurityException e) {
      throw MediaProblem.missing();
    }
    return files.lockStaged(actor.id(), letterId, fileId);
  }
}
