package com.example.bankcards;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads the tables of the design document, so a test compares the code with the one list the design
 * keeps instead of a copy of it.
 */
public final class DesignDocument {

  private static final Path PATH = Path.of("docs", "design.md");
  private static final Pattern CELL_SEPARATOR = Pattern.compile("\\|");
  private static final Pattern PHASE_ROW = Pattern.compile("^\\| \\d+ \\|");

  private DesignDocument() {}

  public static String read() {
    try {
      return Files.readString(PATH);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** The lines from the heading that starts with the prefix up to the next heading. */
  public static List<String> section(List<String> lines, String headingPrefix) {
    List<String> section = new ArrayList<>();
    boolean inside = false;
    for (String line : lines) {
      if (line.startsWith("## ") || line.startsWith("### ")) {
        inside = line.startsWith(headingPrefix);
      } else if (inside) {
        section.add(line);
      }
    }
    return section;
  }

  /** The rows of the table of phases, one per phase. */
  public static List<String> phaseRows(List<String> lines) {
    return section(lines, "### 11.2 ").stream().filter(PHASE_ROW.asPredicate()).toList();
  }

  /** The cells of a table row, stripped, without the empty text before the first separator. */
  public static List<String> cells(String row) {
    return Arrays.stream(CELL_SEPARATOR.split(row)).skip(1).map(String::strip).toList();
  }
}
