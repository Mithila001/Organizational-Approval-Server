package com.oas.server.media;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.FileImageInputStream;
import org.apache.pdfbox.cos.*;
import org.apache.pdfbox.io.MemoryUsageSetting;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import org.apache.pdfbox.io.ScratchFile;
import org.apache.pdfbox.pdfparser.PDFParser;

final class MediaValidation {
  enum Kind {
    JPEG("image/jpeg"),
    PNG("image/png"),
    PDF("application/pdf");

    final String type;

    Kind(String type) {
      this.type = type;
    }
  }

  record Dimensions(Integer width, Integer height) {}

  private static final byte[] PNG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
  private static final Pattern PDF_END =
      Pattern.compile("startxref\\s+(\\d{1,10})\\s+%%EOF[\\s\\x00]*\\z");
  private static final Set<String> BLOCKED_KEYS =
      Set.of(
          "AA",
          "OpenAction",
          "JS",
          "JavaScript",
          "EmbeddedFiles",
          "EF",
          "AF",
          "AcroForm",
          "XFA",
          "RichMediaContent",
          "RichMediaSettings",
          "Collection",
          "FFilter",
          "FDecodeParms");
  private static final Set<String> BLOCKED_TYPES =
      Set.of(
          "EmbeddedFile",
          "Filespec",
          "FileAttachment",
          "RichMedia",
          "Movie",
          "Sound",
          "Screen",
          "3D");

  private static final Set<String> BLOCKED_ACTIONS =
      Set.of(
          "JavaScript",
          "Launch",
          "URI",
          "SubmitForm",
          "ImportData",
          "GoToR",
          "GoToE",
          "Rendition",
          "Movie",
          "Sound",
          "Thread",
          "SetOCGState",
          "Hide",
          "ResetForm",
          "Named",
          "Trans",
          "GoTo3DView",
          "GoToDp",
          "GoToDPart");

  static Kind detect(byte[] header, String contentType) {
    Kind kind;
    if (java.util.Arrays.equals(header, PNG)) {
      kind = Kind.PNG;
    } else if (header.length >= 3
        && header[0] == (byte) 0xff
        && header[1] == (byte) 0xd8
        && header[2] == (byte) 0xff) {
      kind = Kind.JPEG;
    } else if (new String(header, StandardCharsets.US_ASCII).startsWith("%PDF-")) {
      kind = Kind.PDF;
    } else {
      throw MediaProblem.unsupported();
    }
    if (contentType != null && !contentType.isBlank()) {
      String declared = contentType.split(";", 2)[0].strip();
      if (!declared.equalsIgnoreCase(kind.type)
          && !declared.equalsIgnoreCase("application/octet-stream"))
        throw MediaProblem.unsupported();
    }
    return kind;
  }

  static Dimensions validate(Path file, Kind kind) {
    try {
      if (kind == Kind.PDF) {
        validatePdf(file);
        return new Dimensions(null, null);
      }
      if (kind == Kind.PNG) validatePngChunks(file);
      try (var input = new FileImageInputStream(file.toFile())) {
        if (kind == Kind.JPEG) {
          input.seek(input.length() - 2);
          if (input.readUnsignedShort() != 0xffd9) throw MediaProblem.invalid();
          input.seek(0);
        }
        ImageReader reader = ImageIO.getImageReadersByFormatName(kind.name()).next();
        try {
          reader.setInput(input, true, true);
          reader.addIIOReadWarningListener(
              (source, warning) -> {
                throw MediaProblem.invalid();
              });
          int width = reader.getWidth(0), height = reader.getHeight(0);
          if (width <= 0
              || height <= 0
              || width > 8192
              || height > 8192
              || (long) width * height > 16_000_000) throw MediaProblem.invalid();
          reader.read(0).flush();
          return new Dimensions(width, height);
        } finally {
          reader.dispose();
        }
      }
    } catch (MediaProblem e) {
      throw e;
    } catch (IOException | RuntimeException | StackOverflowError e) {
      throw MediaProblem.invalid();
    }
  }

  private static void validatePngChunks(Path file) throws IOException {
    long remaining = Files.size(file) - PNG.length;
    try (var input = new DataInputStream(Files.newInputStream(file))) {
      input.skipNBytes(PNG.length);
      byte[] buffer = new byte[8192];
      for (int chunks = 0; chunks < 10_000 && remaining >= 12; chunks++) {
        int length = input.readInt();
        var bytes = input.readNBytes(4);
        String type = new String(bytes, StandardCharsets.US_ASCII);
        if (length < 0
            || length > remaining - 12
            || type.equals("iCCP")
            || type.equals("zTXt")
            || type.equals("iTXt")
            || type.equals("acTL")
            || (chunks == 0 && !type.equals("IHDR"))) throw MediaProblem.invalid();
        CRC32 crc = new CRC32();
        crc.update(bytes);
        for (int left = length; left > 0; ) {
          int size = Math.min(left, buffer.length);
          input.readFully(buffer, 0, size);
          crc.update(buffer, 0, size);
          left -= size;
        }
        if (input.readInt() != (int) crc.getValue()) throw MediaProblem.invalid();
        remaining -= length + 12L;
        if (type.equals("IEND")) {
          if (length == 0 && remaining == 0) return;
          break;
        }
      }
      throw MediaProblem.invalid();
    }
  }

  private static void validatePdf(Path file) throws IOException {
    try (var source = new RandomAccessReadBufferedFile(file)) {
      long length = source.length();
      source.seek(Math.max(0, length - 2048));
      byte[] tail = new byte[(int) Math.min(length, 2048)];
      if (source.read(tail) != tail.length) throw MediaProblem.invalid();
      var end = PDF_END.matcher(new String(tail, StandardCharsets.US_ASCII));
      if (!end.find()) throw MediaProblem.invalid();
      long offset = Long.parseLong(end.group(1));
      if (offset >= length) throw MediaProblem.invalid();
      source.seek(offset);
      byte[] xref = new byte[5];
      if (source.read(xref) != xref.length
          || !new String(xref, StandardCharsets.US_ASCII).startsWith("xref")
          || !(xref[4] == 10 || xref[4] == 13 || xref[4] == 32 || xref[4] == 9))
        throw MediaProblem.invalid();

      source.seek(0);
      var parser =
          new PDFParser(
              source,
              "",
              null,
              null,
              () ->
                  new ScratchFile(
                      MemoryUsageSetting.setupMixed(2 * 1024 * 1024, 32L * 1024 * 1024))) {
            {
              xrefTrailerResolver =
                  new org.apache.pdfbox.pdfparser.XrefTrailerResolver() {
                    @Override
                    public void setTrailer(COSDictionary trailer) {
                      if (trailer.containsKey(COSName.PREV)
                          || trailer.containsKey(COSName.XREF_STM)
                          || trailer.containsKey(COSName.ENCRYPT)) throw MediaProblem.invalid();
                      super.setTrailer(trailer);
                    }

                    @Override
                    public void setXRef(COSObjectKey key, long offset) {
                      if (++entries > 20_000) throw MediaProblem.invalid();
                      super.setXRef(key, offset);
                    }

                    private int entries;
                  };
            }
          };
      try (var pdf = parser.parse(false)) {
        var document = pdf.getDocument();
        int pages = pdf.getNumberOfPages();
        if (pdf.isEncrypted() || pages < 1 || pages > 200) throw MediaProblem.invalid();
        int actualPages = 0;
        for (var pagesIterator = pdf.getPages().iterator(); pagesIterator.hasNext(); ) {
          pagesIterator.next();
          if (++actualPages > 200) throw MediaProblem.invalid();
        }
        if (pages != actualPages) throw MediaProblem.invalid();

        var pending = new ArrayDeque<COSBase>();
        pending.add(document.getTrailer());
        for (var key : document.getXrefTable().keySet())
          pending.add(document.getObjectFromPool(key));
        Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int inspected = 0;
        while (!pending.isEmpty()) {
          if (++inspected > 100_000) throw MediaProblem.invalid();
          var value = pending.removeLast();
          if (!visited.add(value)) continue;
          if (value instanceof COSObject reference) {
            var target = reference.getObject();
            if (target == null) throw MediaProblem.invalid();
            pending.add(target);
          } else if (value instanceof COSArray array) {
            if (array.size() > 20_000) throw MediaProblem.invalid();
            for (var item : array) if (item != null) pending.add(item);
          } else if (value instanceof COSDictionary dictionary) {
            if (BLOCKED_TYPES.contains(dictionary.getNameAsString(COSName.TYPE, ""))
                || BLOCKED_TYPES.contains(dictionary.getNameAsString(COSName.SUBTYPE, "")))
              throw MediaProblem.invalid();
            if (dictionary instanceof COSStream && dictionary.containsKey(COSName.F))
              throw MediaProblem.invalid();
            var action = dictionary.getDictionaryObject(COSName.S);
            if ((action instanceof COSName name && BLOCKED_ACTIONS.contains(name.getName()))
                || ("Action".equals(dictionary.getNameAsString(COSName.TYPE))
                    && !COSName.getPDFName("GoTo").equals(action))) throw MediaProblem.invalid();
            for (var entry : dictionary.entrySet()) {
              if (BLOCKED_KEYS.contains(entry.getKey().getName())) throw MediaProblem.invalid();
              if (entry.getValue() != null) pending.add(entry.getValue());
            }
          }
          if (pending.size() > 100_000) throw MediaProblem.invalid();
        }
      }
    }
  }
}
