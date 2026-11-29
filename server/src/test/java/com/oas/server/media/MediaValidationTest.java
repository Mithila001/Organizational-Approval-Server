package com.oas.server.media;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MediaValidationTest {
  @Test
  void detectedTypeIsIndependentOfNameAndRejectsWrongDeclarations() {
    byte[] header = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
    assertEquals(
        MediaValidation.Kind.PDF, MediaValidation.detect(header, "application/octet-stream"));
    assertEquals(
        "UNSUPPORTED_MEDIA_TYPE",
        assertThrows(MediaProblem.class, () -> MediaValidation.detect(header, "image/png")).code);
    assertEquals(
        "UNSUPPORTED_MEDIA_TYPE",
        assertThrows(
                MediaProblem.class,
                () ->
                    MediaValidation.detect(
                        "<svg/>".getBytes(StandardCharsets.US_ASCII), "image/svg+xml"))
            .code);
    assertEquals(
        "report.pdf", MediaStaging.displayName("..\\private/report.pdf", MediaValidation.Kind.PDF));
  }

  @Test
  void dimensionsAreCheckedBeforeDecodeAndPngIntegrityIsChecked(@TempDir Path dir)
      throws Exception {
    Path image = dir.resolve("file");
    ImageIO.write(new BufferedImage(8193, 1, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(image, MediaValidation.Kind.PNG));
    ImageIO.write(new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB), "png", image.toFile());
    assertEquals(
        new MediaValidation.Dimensions(4, 2),
        MediaValidation.validate(image, MediaValidation.Kind.PNG));
    Files.write(image, new byte[] {0}, java.nio.file.StandardOpenOption.APPEND);
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(image, MediaValidation.Kind.PNG));

    ImageIO.write(new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB), "jpeg", image.toFile());
    assertEquals(
        new MediaValidation.Dimensions(4, 2),
        MediaValidation.validate(image, MediaValidation.Kind.JPEG));
  }

  @Test
  void classicPdfMustBeStructuralAndPassive(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("file");
    Files.writeString(file, "%PDF-1.7\nnot a document");
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(file, MediaValidation.Kind.PDF));
    try (var pdf = new PDDocument()) {
      pdf.addPage(new PDPage());
      pdf.save(file.toFile(), CompressParameters.NO_COMPRESSION);
      assertEquals(
          new MediaValidation.Dimensions(null, null),
          MediaValidation.validate(file, MediaValidation.Kind.PDF));
      pdf.getDocumentCatalog().setOpenAction(new PDActionJavaScript("void 0"));
      pdf.save(file.toFile(), CompressParameters.NO_COMPRESSION);
    }
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(file, MediaValidation.Kind.PDF));
  }
}
