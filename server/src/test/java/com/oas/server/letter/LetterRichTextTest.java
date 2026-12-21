package com.oas.server.letter;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LetterRichTextTest {
  @Test
  void sanitizesFormattingAndChecksMeaningfulText() {
    String prefix = "oas-richtext-v1\n";
    String result =
        LetterRichText.clean(
            prefix
                + "<p class='align-center unsafe' onclick='x()'><span class='size-18 color-blue evil'>Hello</span><script>alert(1)</script><img src=x></p>");
    assertTrue(result.contains("align-center"));
    assertTrue(result.contains("size-18"));
    assertTrue(result.contains("color-blue"));
    assertFalse(result.contains("onclick"));
    assertFalse(result.contains("evil"));
    assertFalse(result.contains("alert"));
    assertFalse(result.contains("img"));
    assertFalse(LetterRichText.hasText(prefix + "<p>&nbsp;&#8203;<br></p>"));
    assertTrue(LetterRichText.hasText(prefix + "<p><strong>Hello</strong></p>"));
    assertEquals("<plain>\ntext", LetterRichText.clean("<plain>\ntext"));
  }
}
