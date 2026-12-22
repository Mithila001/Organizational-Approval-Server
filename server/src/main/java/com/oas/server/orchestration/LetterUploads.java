package com.oas.server.orchestration;

import com.oas.server.letter.LetterErrorDefinitions;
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
  private final GraphLetterActions graph;
  private final com.oas.server.letter.LetterService letters;

  public LetterUploads(
      LetterLifecycle lifecycle,
      MediaFiles files,
      MediaStaging staging,
      PlatformTransactionManager manager) {
    this(lifecycle, files, staging, manager, null, null);
  }

  @org.springframework.beans.factory.annotation.Autowired
  public LetterUploads(
      LetterLifecycle lifecycle,
      MediaFiles files,
      MediaStaging staging,
      PlatformTransactionManager manager,
      GraphLetterActions graph,
      com.oas.server.letter.LetterService letters) {
    this.graph = graph;
    this.letters = letters;
    this.lifecycle = lifecycle;
    this.files = files;
    this.staging = staging;
    this.transactions = new TransactionTemplate(manager);
  }

  public MediaFiles.Upload upload(Actor actor, UUID letterId, Supplier<MultipartFile> request) {
    return upload(actor, letterId, null, null, request);
  }

  public MediaFiles.Upload upload(
      Actor actor, UUID letterId, UUID task, UUID revision, Supplier<MultipartFile> request) {
    if (letters != null && letters.isGraphLetter(letterId)) {
      var editor =
          transactions.execute(status -> graph.lockEditor(actor, letterId, task, revision));
      return staging.upload(
          actor.id(),
          letterId,
          request,
          () -> {
            var current = graph.lockEditor(actor, letterId, task, revision);
            if (!editor.equals(current)) throw staleEditorContext("STALE_VERSION");
          },
          id -> graph.bindUpload(id, editor));
    }
    if (task != null || revision != null) throw MediaProblem.missing();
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
          throw staleEditorContext(code);
        });
  }

  private static MediaProblem staleEditorContext(String code) {
    var definition =
        switch (code) {
          case "STALE_VERSION" -> LetterErrorDefinitions.STALE_VERSION_CONTEXT;
          case "STALE_STEP" -> LetterErrorDefinitions.STALE_STEP_CONTEXT;
          case "STALE_REVISION" -> LetterErrorDefinitions.STALE_REVISION_CONTEXT;
          default -> throw new IllegalArgumentException("Unsupported editor context failure");
        };
    return new MediaProblem(definition);
  }

  public MediaFiles.Download preview(Actor actor, UUID letterId, UUID fileId) {
    return preview(actor, letterId, fileId, null, null);
  }

  public MediaFiles.Download preview(
      Actor actor, UUID letterId, UUID fileId, UUID task, UUID revision) {
    return transactions.execute(
        status -> files.open(staged(actor, letterId, fileId, task, revision), false));
  }

  public void cancel(Actor actor, UUID letterId, UUID fileId) {
    cancel(actor, letterId, fileId, null, null);
  }

  public void cancel(Actor actor, UUID letterId, UUID fileId, UUID task, UUID revision) {
    transactions.executeWithoutResult(
        status -> {
          staged(actor, letterId, fileId, task, revision);
          files.cancel(fileId);
        });
  }

  private MediaFiles.File staged(
      Actor actor, UUID letterId, UUID fileId, UUID task, UUID revision) {
    if (letters != null && letters.isGraphLetter(letterId)) {
      try {
        var editor = graph.lockEditor(actor, letterId, task, revision);
        var file = files.lockStaged(actor.id(), letterId, fileId);
        graph.requireUploadBinding(fileId, editor);
        return file;
      } catch (com.oas.server.common.ForbiddenOperation e) {
        throw MediaProblem.missing();
      }
    }
    if (task != null || revision != null) throw MediaProblem.missing();
    try {
      lifecycle.lockEditor(actor, letterId);
    } catch (com.oas.server.common.ForbiddenOperation e) {
      throw MediaProblem.missing();
    }
    return files.lockStaged(actor.id(), letterId, fileId);
  }
}
