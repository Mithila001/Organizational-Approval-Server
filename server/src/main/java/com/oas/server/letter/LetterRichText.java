package com.oas.server.letter;

import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

final class LetterRichText {
  private static final String PREFIX = "oas-richtext-v1\n";
  private static final Safelist ALLOWED =
      Safelist.none()
          .addTags(
              "p",
              "br",
              "strong",
              "b",
              "em",
              "i",
              "u",
              "s",
              "h2",
              "h3",
              "ul",
              "ol",
              "li",
              "blockquote",
              "span",
              "mark")
          .addAttributes("p", "class")
          .addAttributes("h2", "class")
          .addAttributes("h3", "class")
          .addAttributes("span", "class")
          .addAttributes("mark", "class")
          .addAttributes("ol", "start");
  private static final Set<String> SIZES =
      Set.of("size-12", "size-14", "size-16", "size-18", "size-24");
  private static final Set<String> COLORS =
      Set.of("color-blue", "color-green", "color-red", "color-purple");
  private static final Set<String> HIGHLIGHTS =
      Set.of("highlight-yellow", "highlight-green", "highlight-blue");
  private static final Set<String> ALIGNMENTS =
      Set.of("align-left", "align-center", "align-right", "align-justify");

  private LetterRichText() {}

  static String clean(String body) {
    if (!body.startsWith(PREFIX)) return body;
    var document =
        Jsoup.parseBodyFragment(
            Jsoup.clean(
                body.substring(PREFIX.length()),
                "",
                ALLOWED,
                new org.jsoup.nodes.Document.OutputSettings().prettyPrint(false)));
    document.outputSettings().prettyPrint(false);
    for (var element : document.body().select("[class]")) {
      var allowed =
          switch (element.tagName()) {
            case "span" ->
                java.util.stream.Stream.concat(SIZES.stream(), COLORS.stream())
                    .collect(java.util.stream.Collectors.toSet());
            case "mark" -> HIGHLIGHTS;
            default -> ALIGNMENTS;
          };
      element.classNames(
          element.classNames().stream()
              .filter(allowed::contains)
              .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new)));
      if (element.classNames().isEmpty()) element.removeAttr("class");
    }
    for (var list : document.body().select("ol[start]")) {
      if (!list.attr("start").matches("[1-9][0-9]{0,8}")) list.removeAttr("start");
    }
    return PREFIX + document.body().html();
  }

  static boolean hasText(String body) {
    String text =
        body.startsWith(PREFIX)
            ? Jsoup.parseBodyFragment(clean(body).substring(PREFIX.length())).text()
            : body;
    return text.codePoints()
        .anyMatch(
            c ->
                !Character.isWhitespace(c)
                    && !Character.isSpaceChar(c)
                    && Character.getType(c) != Character.FORMAT);
  }
}
