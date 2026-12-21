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
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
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
  void classicPdfTrailerCanSpanReaderBuffers(@TempDir Path dir) throws Exception {
    Path file = dir.resolve("buffer-boundary.pdf");
    try (var pdf = new PDDocument()) {
      pdf.addPage(new PDPage());
      pdf.getDocumentInformation().setTitle("T".repeat(4_100));
      pdf.save(file.toFile(), CompressParameters.NO_COMPRESSION);
    }
    long size = Files.size(file);
    assertNotEquals((size - 2048) / 4096, (size - 1) / 4096);
    assertEquals(
        new MediaValidation.Dimensions(null, null),
        MediaValidation.validate(file, MediaValidation.Kind.PDF));
  }

  @Test
  void compressedPdfCanContainPassivePagesButStillRejectsActions(@TempDir Path dir)
      throws Exception {
    Path passive = dir.resolve("compressed.pdf");
    Path active = dir.resolve("active.pdf");
    try (var pdf = new PDDocument()) {
      pdf.addPage(new PDPage());
      pdf.save(passive.toFile());
      pdf.getDocumentCatalog().setOpenAction(new PDActionJavaScript("void 0"));
      pdf.save(active.toFile());
    }
    assertEquals(
        new MediaValidation.Dimensions(null, null),
        MediaValidation.validate(passive, MediaValidation.Kind.PDF));
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(active, MediaValidation.Kind.PDF));
  }

  @Test
  void onlyDirectUserActivatedWebLinksAreAccepted(@TempDir Path dir) throws Exception {
    Path linked = dir.resolve("linked.pdf");
    Path automatic = dir.resolve("automatic.pdf");
    Path local = dir.resolve("local.pdf");
    try (var pdf = new PDDocument()) {
      var page = new PDPage();
      pdf.addPage(page);
      var action = new PDActionURI();
      action.setURI("https://example.org/report");
      action.getCOSObject().setDirect(true);
      var link = new PDAnnotationLink();
      link.setAction(action);
      page.getAnnotations().add(link);
      pdf.save(linked.toFile(), CompressParameters.NO_COMPRESSION);
      pdf.getDocumentCatalog().setOpenAction(action);
      pdf.save(automatic.toFile(), CompressParameters.NO_COMPRESSION);
      pdf.getDocumentCatalog().setOpenAction(null);
      action.setURI("file:///outside.pdf");
      pdf.save(local.toFile(), CompressParameters.NO_COMPRESSION);
    }
    assertEquals(
        new MediaValidation.Dimensions(null, null),
        MediaValidation.validate(linked, MediaValidation.Kind.PDF));
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(automatic, MediaValidation.Kind.PDF));
    assertThrows(
        MediaProblem.class, () -> MediaValidation.validate(local, MediaValidation.Kind.PDF));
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
