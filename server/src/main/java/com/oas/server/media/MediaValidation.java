package com.oas.server.media;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.InflaterInputStream;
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

  private static final org.slf4j.Logger LOG =
      org.slf4j.LoggerFactory.getLogger(MediaValidation.class);
  private static final int MAX_PDF_OBJECTS = 20_000;
  private static final int MAX_PDF_STRUCTURAL_BYTES = 8 * 1024 * 1024;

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
          if (input.readUnsignedShort() != 0xffd9) throw reject("JPEG_MISSING_END");
          input.seek(0);
        }
        ImageReader reader = ImageIO.getImageReadersByFormatName(kind.name()).next();
        try {
          reader.setInput(input, true, true);
          reader.addIIOReadWarningListener(
              (source, warning) -> {
                throw reject("IMAGE_DECODER_WARNING");
              });
          int width = reader.getWidth(0), height = reader.getHeight(0);
          if (width <= 0
              || height <= 0
              || width > 8192
              || height > 8192
              || (long) width * height > 16_000_000) throw reject("IMAGE_DIMENSIONS");
          reader.read(0).flush();
          return new Dimensions(width, height);
        } finally {
          reader.dispose();
        }
      }
    } catch (MediaProblem e) {
      throw e;
    } catch (IOException | RuntimeException | StackOverflowError e) {
      throw reject(kind == Kind.PDF ? "PDF_PARSE" : "IMAGE_PARSE");
    }
  }

  private static MediaProblem reject(String reason) {
    // Log only stable, server-defined categories. Parser messages can contain document bytes.
    LOG.info("Media validation rejected [reason={}]", reason);
    return MediaProblem.invalid();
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
            || (chunks == 0 && !type.equals("IHDR"))) throw reject("PNG_CHUNK_POLICY");
        CRC32 crc = new CRC32();
        crc.update(bytes);
        for (int left = length; left > 0; ) {
          int size = Math.min(left, buffer.length);
          input.readFully(buffer, 0, size);
          crc.update(buffer, 0, size);
          left -= size;
        }
        if (input.readInt() != (int) crc.getValue()) throw reject("PNG_CHUNK_CHECKSUM");
        remaining -= length + 12L;
        if (type.equals("IEND")) {
          if (length == 0 && remaining == 0) return;
          break;
        }
      }
      throw reject("PNG_MISSING_OR_INVALID_END");
    }
  }

  private static void validatePdf(Path file) throws IOException {
    try (var source = new RandomAccessReadBufferedFile(file)) {
      long length = source.length();
      source.seek(Math.max(0, length - 2048));
      byte[] tail = new byte[(int) Math.min(length, 2048)];
      source.readFully(tail);
      var end = PDF_END.matcher(new String(tail, StandardCharsets.US_ASCII));
      if (!end.find()) throw reject("PDF_TRAILER");
      long offset = Long.parseLong(end.group(1));
      if (offset <= 0 || offset >= length) throw reject("PDF_XREF_OFFSET");

      source.seek(0);
      var parser = new BoundedPdfParser(source, offset);
      try (var pdf = parser.parse(false)) {
        var document = pdf.getDocument();
        int pages = pdf.getNumberOfPages();
        if (pdf.isEncrypted() || pages < 1 || pages > 200)
          throw reject("PDF_ENCRYPTION_OR_PAGE_LIMIT");
        int actualPages = 0;
        int annotationCount = 0;
        Set<COSDictionary> pageLinks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var pagesIterator = pdf.getPages().iterator(); pagesIterator.hasNext(); ) {
          var page = pagesIterator.next();
          if (++actualPages > 200) throw reject("PDF_PAGE_LIMIT");
          if (page.getCOSObject().getDictionaryObject(COSName.ANNOTS)
              instanceof COSArray annotations) {
            if (annotations.size() > MAX_PDF_OBJECTS
                || (annotationCount += annotations.size()) > 100_000)
              throw reject("PDF_OBJECT_GRAPH_LIMIT");
            for (int i = 0; i < annotations.size(); i++) {
              if (annotations.getObject(i) instanceof COSDictionary annotation
                  && COSName.getPDFName("Link").equals(annotation.getItem(COSName.SUBTYPE))
                  && (!annotation.containsKey(COSName.TYPE)
                      || COSName.getPDFName("Annot").equals(annotation.getItem(COSName.TYPE))))
                pageLinks.add(annotation);
            }
          }
        }
        if (pages != actualPages) throw reject("PDF_PAGE_TREE");

        var pending = new ArrayDeque<COSBase>();
        pending.add(document.getTrailer());
        for (var key : document.getXrefTable().keySet())
          pending.add(document.getObjectFromPool(key));
        Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        int inspected = 0;
        while (!pending.isEmpty()) {
          if (++inspected > 100_000) throw reject("PDF_OBJECT_GRAPH_LIMIT");
          var value = pending.removeLast();
          if (!visited.add(value)) continue;
          if (value instanceof COSObject reference) {
            var target = reference.getObject();
            if (target == null) throw reject("PDF_UNRESOLVED_REFERENCE");
            pending.add(target);
          } else if (value instanceof COSArray array) {
            if (array.size() > MAX_PDF_OBJECTS) throw reject("PDF_OBJECT_GRAPH_LIMIT");
            for (var item : array) if (item != null) pending.add(item);
          } else if (value instanceof COSDictionary dictionary) {
            if (BLOCKED_TYPES.contains(dictionary.getNameAsString(COSName.TYPE, ""))
                || BLOCKED_TYPES.contains(dictionary.getNameAsString(COSName.SUBTYPE, "")))
              throw reject("PDF_BLOCKED_OBJECT");
            if (dictionary instanceof COSStream && dictionary.containsKey(COSName.F))
              throw reject("PDF_EXTERNAL_STREAM");
            var action = dictionary.getDictionaryObject(COSName.S);
            if ((action instanceof COSName name && BLOCKED_ACTIONS.contains(name.getName()))
                || ("Action".equals(dictionary.getNameAsString(COSName.TYPE))
                    && !COSName.getPDFName("GoTo").equals(action)))
              throw reject("PDF_BLOCKED_ACTION");
            for (var entry : dictionary.entrySet()) {
              if (BLOCKED_KEYS.contains(entry.getKey().getName()))
                throw reject("PDF_BLOCKED_FEATURE");
              if (COSName.A.equals(entry.getKey())
                  && entry.getValue() instanceof COSDictionary linkAction
                  && COSName.URI.equals(linkAction.getItem(COSName.S))
                  && pageLinks.contains(dictionary)
                  && !dictionary.containsKey(COSName.S)) {
                validateLink(linkAction);
                continue;
              }
              if (entry.getValue() != null) pending.add(entry.getValue());
            }
          }
          if (pending.size() > 100_000) throw reject("PDF_OBJECT_GRAPH_LIMIT");
        }
      }
    }
  }

  private static void validateLink(COSDictionary action) {
    // Only a direct, user-activated Link annotation may carry a web URL.
    // Require simple values and reject chained actions and additional behavior.
    if (action instanceof COSStream
        || !Set.of(COSName.TYPE, COSName.S, COSName.URI).containsAll(action.keySet())
        || (action.containsKey(COSName.TYPE)
            && !COSName.getPDFName("Action").equals(action.getItem(COSName.TYPE)))
        || !(action.getItem(COSName.URI) instanceof COSString destination))
      throw reject("PDF_UNSUPPORTED_LINK");
    try {
      String address = destination.getString();
      if (address.length() > 4096) throw reject("PDF_UNSUPPORTED_LINK");
      URI uri = URI.create(address);
      if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
          || uri.getHost() == null
          || uri.getRawUserInfo() != null) throw reject("PDF_UNSUPPORTED_LINK");
    } catch (IllegalArgumentException invalid) {
      throw reject("PDF_UNSUPPORTED_LINK");
    }
  }

  private static final class BoundedPdfParser extends PDFParser {
    private int structuralBytesRemaining = MAX_PDF_STRUCTURAL_BYTES;
    private int compressedObjects;

    BoundedPdfParser(RandomAccessReadBufferedFile source, long expectedXref) throws IOException {
      super(
          source,
          "",
          null,
          null,
          () -> new ScratchFile(MemoryUsageSetting.setupMixed(2 * 1024 * 1024, 32L * 1024 * 1024)));
      xrefTrailerResolver =
          new org.apache.pdfbox.pdfparser.XrefTrailerResolver() {
            private int entries;
            private boolean seen;

            @Override
            public void nextXrefObj(long offset, XRefType type) {
              if (seen || offset != expectedXref) throw reject("PDF_XREF_OFFSET_OR_CHAIN");
              seen = true;
              super.nextXrefObj(offset, type);
            }

            @Override
            public void setTrailer(COSDictionary trailer) {
              if (trailer.containsKey(COSName.PREV)
                  || trailer.containsKey(COSName.XREF_STM)
                  || trailer.containsKey(COSName.ENCRYPT)) throw reject("PDF_UNSUPPORTED_TRAILER");
              if (trailer instanceof COSStream
                  && !COSName.XREF.equals(trailer.getItem(COSName.TYPE)))
                throw reject("PDF_INVALID_XREF_STREAM");
              super.setTrailer(trailer);
            }

            @Override
            public void setXRef(COSObjectKey key, long offset) {
              if (++entries > MAX_PDF_OBJECTS) throw reject("PDF_XREF_LIMIT");
              super.setXRef(key, offset);
            }
          };
    }

    @Override
    protected COSStream parseCOSStream(COSDictionary dictionary) throws IOException {
      COSBase type = dictionary.getItem(COSName.TYPE);
      boolean xref = COSName.XREF.equals(type);
      if (!xref && !COSName.OBJ_STM.equals(type)) return super.parseCOSStream(dictionary);

      if (xref) {
        validateXrefLayout(dictionary);
      } else {
        int count = boundedInteger(dictionary.getItem(COSName.N), 1, MAX_PDF_OBJECTS);
        boundedInteger(dictionary.getItem(COSName.FIRST), 1, MAX_PDF_STRUCTURAL_BYTES);
        compressedObjects += count;
        if (compressedObjects > MAX_PDF_OBJECTS) throw reject("PDF_COMPRESSED_OBJECT_LIMIT");
      }
      var filter = dictionary.getItem(COSName.FILTER);
      if (filter != null && !COSName.FLATE_DECODE.equals(filter))
        throw reject("PDF_STRUCTURAL_STREAM_FILTER");
      if (!xref && dictionary.containsKey(COSName.DECODE_PARMS))
        throw reject("PDF_STRUCTURAL_STREAM_PARAMETERS");

      var stream = super.parseCOSStream(dictionary);
      // PDFBox expands structural streams eagerly. Bound the raw Flate output before
      // letting PDFBox decode it, while leaving page content and embedded images unopened.
      try (var raw = stream.createRawInputStream();
          var decoded = filter == null ? raw : new InflaterInputStream(raw)) {
        byte[] buffer = new byte[8192];
        for (int read; (read = decoded.read(buffer)) != -1; ) {
          structuralBytesRemaining -= read;
          if (structuralBytesRemaining < 0) throw reject("PDF_STRUCTURAL_STREAM_LIMIT");
        }
      } catch (IOException | RuntimeException failure) {
        stream.close();
        throw failure;
      }
      return stream;
    }

    @Override
    protected COSBase parseObjectStreamObject(long streamNumber, COSObjectKey key)
        throws IOException {
      var source = document.getObjectFromPool(new COSObjectKey(streamNumber, 0)).getObject();
      if (!(source instanceof COSStream stream)
          || !COSName.OBJ_STM.equals(stream.getItem(COSName.TYPE)))
        throw reject("PDF_INVALID_OBJECT_STREAM");
      return super.parseObjectStreamObject(streamNumber, key);
    }

    private static void validateXrefLayout(COSDictionary dictionary) {
      int size = boundedInteger(dictionary.getItem(COSName.SIZE), 1, MAX_PDF_OBJECTS + 1);
      if (!(dictionary.getItem(COSName.W) instanceof COSArray widths) || widths.size() != 3)
        throw reject("PDF_INVALID_XREF_STREAM");
      int width = 0;
      for (var field : widths) width += boundedInteger(field, 0, 8);
      if (width < 1 || width > 20) throw reject("PDF_INVALID_XREF_STREAM");
      if (dictionary.getItem(COSName.INDEX) != null) {
        if (!(dictionary.getItem(COSName.INDEX) instanceof COSArray ranges)
            || ranges.size() == 0
            || ranges.size() > 2 * size
            || ranges.size() % 2 != 0) throw reject("PDF_INVALID_XREF_STREAM");
        int lastEnd = 0;
        for (int i = 0; i < ranges.size(); i += 2) {
          int start = boundedInteger(ranges.get(i), lastEnd, size - 1);
          lastEnd = start + boundedInteger(ranges.get(i + 1), 1, size - start);
        }
      }
      if (dictionary.getItem(COSName.DECODE_PARMS) != null) {
        if (!(dictionary.getItem(COSName.DECODE_PARMS) instanceof COSDictionary parameters)
            || !COSName.FLATE_DECODE.equals(dictionary.getItem(COSName.FILTER)))
          throw reject("PDF_STRUCTURAL_STREAM_PARAMETERS");
        if (parameters.containsKey(COSName.PREDICTOR)) {
          int predictor = boundedInteger(parameters.getItem(COSName.PREDICTOR), 1, 15);
          if (predictor != 1 && predictor < 10) throw reject("PDF_STRUCTURAL_STREAM_PARAMETERS");
          if (predictor != 1 && !parameters.containsKey(COSName.COLUMNS) && width != 1)
            throw reject("PDF_STRUCTURAL_STREAM_PARAMETERS");
        }
        if (parameters.containsKey(COSName.COLUMNS))
          boundedInteger(parameters.getItem(COSName.COLUMNS), width, width);
        if (parameters.containsKey(COSName.COLORS))
          boundedInteger(parameters.getItem(COSName.COLORS), 1, 1);
        if (parameters.containsKey(COSName.BITS_PER_COMPONENT))
          boundedInteger(parameters.getItem(COSName.BITS_PER_COMPONENT), 8, 8);
      }
    }

    private static int boundedInteger(COSBase value, int min, int max) {
      if (!(value instanceof COSInteger integer)
          || integer.longValue() < min
          || integer.longValue() > max) throw reject("PDF_STRUCTURAL_RANGE");
      return integer.intValue();
    }
  }
}
