package com.oas.server.media;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.oas.server.common.FoundationProperties;
import com.oas.server.common.ScannerConnection;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class MediaStagingTest {
  @Test
  void disabledScanningPermitsValidLetterAndProfileMedia(@TempDir Path root) throws Exception {
    var properties =
        new FoundationProperties(
            new FoundationProperties.Scanner(
                false, "127.0.0.1", 3310, Duration.ofSeconds(1), Duration.ofSeconds(1)),
            null,
            new FoundationProperties.Limits(1024, 4096, 10, 65536),
            null,
            null);
    var files = mock(MediaFiles.class);
    when(files.root()).thenReturn(root);
    when(files.temp(any())).thenAnswer(call -> root.resolve(call.getArgument(0).toString()));
    var manager = mock(PlatformTransactionManager.class);
    when(manager.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
    var staging = new MediaStaging(files, properties, new ScannerConnection(properties), manager);
    var output = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
    var png = new MockMultipartFile("file", "image.png", "image/png", output.toByteArray());
    var actor = UUID.randomUUID();
    var letter = UUID.randomUUID();
    output.reset();
    try (var document = new PDDocument()) {
      document.addPage(new PDPage());
      document.save(output);
    }
    var pdf = new MockMultipartFile("file", "note.pdf", "application/pdf", output.toByteArray());

    staging.upload(actor, letter, () -> png, () -> {});
    staging.upload(actor, letter, () -> png, () -> {});
    staging.upload(actor, letter, () -> pdf, () -> {});
    staging.uploadProfile(actor, actor, () -> png, () -> {}, id -> {});

    verify(files, times(3)).promote(any(), eq(actor), eq(letter), any());
    verify(files).promoteProfile(any(), eq(actor), eq(actor), any());
  }
}
