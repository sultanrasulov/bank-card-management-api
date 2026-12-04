package com.example.bankcards.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.bankcards.DesignDocument;
import com.example.bankcards.entity.DomainCode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Compares the codes the code base defines with the table of error codes in the design: every code
 * has a row with its status, and every row of a delivered phase has a code.
 */
class ErrorCatalogTest {

  private static final Pattern CODE_ROW = Pattern.compile("^\\| `([a-z_.]+)` \\|");
  private static final Pattern STATUS = Pattern.compile("^(\\d{3})");

  @Test
  void theCatalogMatchesTheDesign() {
    Map<String, Integer> catalog = new HashMap<>();
    Arrays.stream(ErrorCode.values())
        .forEach(code -> catalog.put(code.code(), code.status().value()));
    Arrays.stream(DomainCode.values())
        .forEach(code -> catalog.put(code.code(), statusOf(code.category())));

    assertThat(problems(DesignDocument.read(), catalog)).isEmpty();
  }

  // A field code appears only in errors, never as a problem's own code; the specification lists
  // the two apart.
  @Test
  void theFieldCodesAreTheCodesTheDesignMarksAsFields() {
    Set<String> marked = new TreeSet<>();
    for (String line : DesignDocument.section(DesignDocument.read().lines().toList(), "### 4.4 ")) {
      Matcher row = CODE_ROW.matcher(line);
      if (row.find() && DesignDocument.cells(line).get(1).endsWith(", field")) {
        marked.add(row.group(1));
      }
    }
    List<String> defined =
        Stream.concat(ErrorCatalog.problemCodes().stream(), ErrorCatalog.fieldCodes().stream())
            .toList();

    assertThat(ErrorCatalog.fieldCodes())
        .containsExactlyElementsOf(marked.stream().filter(defined::contains).toList());
  }

  @Test
  void theCatalogHoldsEveryCodeOnce() {
    List<String> all =
        Stream.concat(
                Arrays.stream(ErrorCode.values()).map(ErrorCode::code),
                Arrays.stream(DomainCode.values()).map(DomainCode::code))
            .sorted()
            .toList();

    assertThat(
            Stream.concat(ErrorCatalog.problemCodes().stream(), ErrorCatalog.fieldCodes().stream())
                .sorted())
        .containsExactlyElementsOf(all);
    assertThat(ErrorCatalog.problemCodes()).isSorted();
    assertThat(ErrorCatalog.fieldCodes()).isSorted();
  }

  @Test
  void codesAreUnique() {
    assertThat(
            Stream.concat(
                Arrays.stream(ErrorCode.values()).map(ErrorCode::code),
                Arrays.stream(DomainCode.values()).map(DomainCode::code)))
        .doesNotHaveDuplicates();
  }

  @Test
  void aDomainCodeAnswersTheStatusOfItsCategory() {
    String design =
        design(
            List.of(
                row("money.invalid", "400, field", "1"),
                row("card.not_found", "404", "1"),
                row("card.not_active", "400", "1")),
            "planned");

    assertThat(
            problems(
                design,
                Map.of(
                    "money.invalid", statusOf(DomainCode.Category.INVALID),
                    "card.not_found", statusOf(DomainCode.Category.NOT_FOUND),
                    "card.not_active", statusOf(DomainCode.Category.CONFLICT))))
        .containsExactly("card.not_active answers 409, but its row in design section 4.4 says 400");
  }

  private static int statusOf(DomainCode.Category category) {
    return DomainCodes.status(category).value();
  }

  @Test
  void aCodeWithoutARowFails() {
    String design = design(List.of(row("internal", "500", "1")), "planned");

    assertThat(problems(design, Map.of("internal", 500, "card.lost", 404)))
        .containsExactly("card.lost has no row in design section 4.4");
  }

  @Test
  void aCodeWithAnotherStatusThanItsRowFails() {
    String design = design(List.of(row("internal", "500", "1")), "planned");

    assertThat(problems(design, Map.of("internal", 503)))
        .containsExactly("internal answers 503, but its row in design section 4.4 says 500");
  }

  @Test
  void aFieldCodeIsReadWithItsStatus() {
    String design = design(List.of(row("money.invalid", "400, field", "1")), "planned");

    assertThat(problems(design, Map.of("money.invalid", 400))).isEmpty();
  }

  @Test
  void aRowOfADeliveredPhaseWithoutACodeFails() {
    String design =
        design(
            List.of(row("internal", "500", "1"), row("request.malformed", "400", "1")),
            "delivered");

    assertThat(problems(design, Map.of("internal", 500)))
        .containsExactly(
            "request.malformed belongs to the delivered phase 1, but the code base does not define it");
  }

  @Test
  void aRowOfAPlannedPhaseNeedsNoCodeYet() {
    String design =
        design(
            List.of(row("internal", "500", "1"), row("request.malformed", "400", "1")), "planned");

    assertThat(problems(design, Map.of("internal", 500))).isEmpty();
  }

  @Test
  void aDocumentWithoutCodeRowsFails() {
    assertThat(problems(design(List.of(), "planned"), Map.of()))
        .containsExactly("No code row found in design section 4.4");
  }

  private static List<String> problems(String design, Map<String, Integer> catalog) {
    List<String> lines = design.lines().toList();
    Map<String, List<String>> rows = new TreeMap<>();
    for (String line : DesignDocument.section(lines, "### 4.4 ")) {
      Matcher row = CODE_ROW.matcher(line);
      if (row.find()) {
        rows.put(row.group(1), DesignDocument.cells(line));
      }
    }
    if (rows.isEmpty()) {
      return List.of("No code row found in design section 4.4");
    }
    Set<String> delivered = new TreeSet<>();
    for (String row : DesignDocument.phaseRows(lines)) {
      List<String> cells = DesignDocument.cells(row);
      if (cells.get(cells.size() - 1).equals("delivered")) {
        delivered.add(cells.get(0));
      }
    }

    List<String> problems = new ArrayList<>();
    new TreeMap<>(catalog)
        .forEach((code, status) -> {
          List<String> row = rows.get(code);
          if (row == null) {
            problems.add(code + " has no row in design section 4.4");
            return;
          }
          Matcher written = STATUS.matcher(row.get(1));
          String expected = written.find() ? written.group(1) : row.get(1);
          if (!expected.equals(String.valueOf(status))) {
            problems.add(
                code
                    + " answers "
                    + status
                    + ", but its row in design section 4.4 says "
                    + expected);
          }
        });
    rows.forEach((code, row) -> {
      String phase = row.get(row.size() - 1);
      if (delivered.contains(phase) && !catalog.containsKey(code)) {
        problems.add(
            code
                + " belongs to the delivered phase "
                + phase
                + ", but the code base does not define it");
      }
    });
    return problems;
  }

  private static String row(String code, String status, String phase) {
    return "| `" + code + "` | " + status + " | Something | " + phase + " |";
  }

  private static String design(List<String> codeRows, String stateOfPhaseOne) {
    return String.join(
        "\n",
        "### 4.4 Errors",
        "| Code | Status | When | Phase |",
        "|---|---|---|---|",
        String.join("\n", codeRows),
        "## 5. Security",
        "### 11.2 Phases",
        "| # | Branch | Delivers | Requirements | State |",
        "|---|---|---|---|---|",
        "| 1 | `feature/example` | Something | R1 | " + stateOfPhaseOne + " |",
        "### 11.3 Next");
  }
}
