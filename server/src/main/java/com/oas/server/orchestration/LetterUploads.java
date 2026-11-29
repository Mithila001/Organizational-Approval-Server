package com.oas.server.orchestration;

import com.oas.server.letter.LetterService;
import com.oas.server.letter.LetterService.Actor;
import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LetterUploads {
  private final LetterService letters;
  private final MediaFiles files;
  private final MediaStaging staging;
  private final TransactionTemplate transactions;

  public LetterUploads(
      LetterService letters,
      MediaFiles files,
      MediaStaging staging,
      PlatformTransactionManager manager) {
    this.letters = letters;
    this.files = files;
    this.staging = staging;
    this.transactions = new TransactionTemplate(manager);
  }

  public MediaFiles.Upload upload(Actor actor, UUID letterId, Supplier<MultipartFile> request) {
    long version =
        transactions.execute(status -> letters.lockEditableDraft(actor, letterId).version());
    return staging.upload(
        actor.id(),
        letterId,
        request,
        () ->
            LetterService.checkVersion(
                letters.lockEditableDraft(actor, letterId).version(), version));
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
      letters.lockEditableDraft(actor, letterId);
    } catch (SecurityException e) {
      throw MediaProblem.missing();
    }
    return files.lockStaged(actor.id(), letterId, fileId);
  }
}
