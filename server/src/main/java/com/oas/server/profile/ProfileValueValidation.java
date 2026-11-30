package com.oas.server.profile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Fixed scalar validation; profile definitions never contain executable expressions. */
public final class ProfileValueValidation {
  private ProfileValueValidation() {}

  public static Object normalize(ProfileFieldService.Definition field, Object value) {
    if (value == null) return null;
    if (value instanceof String text) {
      value = text.strip();
      if (((String) value).isEmpty()) return null;
      if (((String) value).indexOf(0) >= 0) throw invalid();
    }
    switch (field.type()) {
      case BOOLEAN -> {
        if (!(value instanceof Boolean)) throw invalid();
      }
      case NUMBER -> {
        if (!(value instanceof Number)) throw invalid();
        try {
          BigDecimal number = new BigDecimal(value.toString());
          if (number.precision() > 24
              || Math.abs(number.scale()) > 8
              || (field.minimum() != null && number.compareTo(field.minimum()) < 0)
              || (field.maximum() != null && number.compareTo(field.maximum()) > 0))
            throw invalid();
          value = number;
        } catch (NumberFormatException error) {
          throw invalid();
        }
      }
      case SHORT_TEXT, LONG_TEXT, EMAIL, PHONE, DATE, SINGLE_SELECT -> {
        if (!(value instanceof String text)) throw invalid();
        int maximum = field.type() == ProfileFieldService.Type.LONG_TEXT ? 4000 : 250;
        if (text.length() > maximum) throw invalid();
        switch (field.type()) {
          case EMAIL -> {
            if (!text.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw invalid();
          }
          case PHONE -> {
            if (text.length() > 50
                || !text.matches("[+0-9(). /#-]{3,50}")
                || !text.matches(".*[0-9].*")) throw invalid();
          }
          case DATE -> {
            try {
              if (!LocalDate.parse(text).toString().equals(text)) throw invalid();
            } catch (DateTimeParseException error) {
              throw invalid();
            }
          }
          case SINGLE_SELECT -> {
            if (field.options().stream()
                .noneMatch(option -> option.active() && option.key().equals(text))) throw invalid();
          }
          default -> {}
        }
      }
    }
    return value;
  }

  private static IllegalArgumentException invalid() {
    return new IllegalArgumentException("Invalid profile field value");
  }
}
