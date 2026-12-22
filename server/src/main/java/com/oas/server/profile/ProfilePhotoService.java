package com.oas.server.profile;

import com.oas.server.media.MediaFiles;
import com.oas.server.media.MediaProblem;
import com.oas.server.media.MediaStaging;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfilePhotoService {
  @io.swagger.v3.oas.annotations.media.Schema(name = "EmployeeProfilePhoto")
  public record Photo(UUID userId, long version, boolean present) {}

  private final JdbcTemplate jdbc;
  private final ProfileAccess access;
  private final MediaFiles files;
  private final MediaStaging staging;
  private final TransactionTemplate transactions;

  public ProfilePhotoService(
      JdbcTemplate jdbc,
      ProfileAccess access,
      MediaFiles files,
      MediaStaging staging,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.access = access;
    this.files = files;
    this.staging = staging;
    this.transactions = new TransactionTemplate(manager);
  }

  public Photo replace(
      UUID actor, int credentials, UUID user, long expected, Supplier<MultipartFile> request) {
    Runnable recheck =
        () -> access.version(access.authorize(actor, credentials, user, true), expected);
    transactions.executeWithoutResult(status -> recheck.run());
    staging.uploadProfile(
        actor,
        user,
        request,
        recheck,
        id -> {
          var target = access.authorize(actor, credentials, user, true);
          access.version(target, expected);
          var file = files.lock(id);
          if (!user.equals(file.profileUser())
              || file.letter() != null
              || !file.uploader().equals(actor)
              || !file.state().equals("READY")
              || !(file.attachment().mediaType().equals("image/jpeg")
                  || file.attachment().mediaType().equals("image/png")))
            throw MediaProblem.missing();
          var previous =
              jdbc.queryForList(
                  "SELECT file_id FROM user_profile_photos WHERE user_id=? FOR UPDATE",
                  UUID.class,
                  user);
          // A current photograph's ownership is enforced by a composite foreign key as well.
          jdbc.update(
              """
          INSERT INTO user_profile_photos(user_id,file_id) VALUES(?,?)
          ON CONFLICT(user_id) DO UPDATE SET file_id=EXCLUDED.file_id,updated_at=now()
          """,
              user,
              id);
          files.attached(id);
          for (UUID old : previous) {
            files.lock(old);
            files.detached(old);
          }
          access.changed(
              actor,
              target,
              Map.of("photoChanged", true, "photoPresent", true, "version", expected + 1));
        });
    return new Photo(user, expected + 1, true);
  }

  @Transactional
  public Photo remove(UUID actor, int credentials, UUID user, long expected) {
    var target = access.authorize(actor, credentials, user, true);
    access.version(target, expected);
    var previous =
        jdbc.queryForList(
            "SELECT file_id FROM user_profile_photos WHERE user_id=? FOR UPDATE", UUID.class, user);
    if (previous.isEmpty()) return new Photo(user, expected, false);
    files.lock(previous.getFirst());
    jdbc.update("DELETE FROM user_profile_photos WHERE user_id=?", user);
    files.detached(previous.getFirst());
    access.changed(
        actor,
        target,
        Map.of("photoChanged", true, "photoPresent", false, "version", expected + 1));
    return new Photo(user, expected + 1, false);
  }

  @Transactional
  public MediaFiles.Download open(UUID actor, int credentials, UUID user) {
    access.authorize(actor, credentials, user, false);
    UUID id =
        jdbc
            .queryForList(
                "SELECT file_id FROM user_profile_photos WHERE user_id=?", UUID.class, user)
            .stream()
            .findFirst()
            .orElseThrow(MediaProblem::missing);
    var file = files.lock(id);
    if (!user.equals(file.profileUser())
        || file.letter() != null
        || !(file.attachment().mediaType().equals("image/jpeg")
            || file.attachment().mediaType().equals("image/png"))) throw MediaProblem.missing();
    return files.open(file, true);
  }
}
