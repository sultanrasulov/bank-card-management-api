package com.example.bankcards;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectPackage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestSource;
import org.junit.platform.engine.TestTag;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/**
 * Checks that every requirement of a delivered phase has evidence: a test tagged with its number,
 * or a row in the table of evidence outside tests. The requirements, the phases and that table are
 * read from the design document, so the list lives in one place.
 */
class TraceabilityTest {

  private static final Path DESIGN = Path.of("docs", "design.md");
  private static final String ROOT = "com.example.bankcards";

  private static final Pattern REQUIREMENT = Pattern.compile("R(\\d+)");
  private static final Pattern REQUIREMENT_TAG = Pattern.compile("R\\d+");
  private static final Pattern REQUIREMENT_ROW = Pattern.compile("^\\| (R\\d+) \\|");
  private static final Pattern PHASE_ROW = Pattern.compile("^\\| \\d+ \\|");
  private static final Pattern CELL_SEPARATOR = Pattern.compile("\\|");
  private static final Set<String> STATES = Set.of("planned", "delivered");

  // Ordered by number for reading, but never equal for two spellings: R024 is not R24 to -Dgroups.
  private static final Comparator<String> BY_NUMBER =
      Comparator.<String>comparingInt(requirement -> Integer.parseInt(requirement.substring(1)))
          .thenComparing(Comparator.naturalOrder());

  @Test
  void everyDeliveredRequirementHasEvidence() throws IOException {
    assertThat(problems(Files.readString(DESIGN), discoverRequirementTags())).isEmpty();
  }

  @Test
  void aRequirementOfADeliveredPhaseWithoutEvidenceFails() {
    String design = design(List.of("R1", "R2"), List.of(phase("R1, R2", "delivered")), List.of());

    assertThat(problems(design, tags("R1"))).containsExactly(missingEvidence("R2"));
  }

  @Test
  void aRequirementOfAPlannedPhaseNeedsNoEvidence() {
    String design = design(List.of("R1"), List.of(phase("R1", "planned")), List.of());

    assertThat(problems(design, tags())).isEmpty();
  }

  @Test
  void aRequirementInSeveralPhasesIsRequiredOnceTheFirstIsDelivered() {
    String design =
        design(
            List.of("R1"),
            List.of(phase("R1 (first codes)", "delivered"), phase("R1", "planned")),
            List.of());

    assertThat(problems(design, tags())).containsExactly(missingEvidence("R1"));
  }

  @Test
  void aRequirementOfNoPhaseIsRequiredFromTheStart() {
    String design = design(List.of("R1", "R2"), List.of(phase("R1", "planned")), List.of());

    assertThat(problems(design, tags())).containsExactly(missingEvidence("R2"));
  }

  @Test
  void aRowOutsideTestsIsEvidence() {
    String design = design(List.of("R1"), List.of(phase("R1", "delivered")), List.of("R1"));

    assertThat(problems(design, tags())).isEmpty();
  }

  @Test
  void aTagWithAnUnknownNumberFails() {
    String design = design(List.of("R1"), List.of(phase("—", "delivered")), List.of());

    assertThat(problems(design, tags("R1", "R9")))
        .containsExactly("Tag R9 on Example#test() names no requirement of design section 1.1");
  }

  @Test
  void aTagWithALeadingZeroFails() {
    String design = design(List.of("R1"), List.of(phase("R1", "delivered")), List.of());

    assertThat(problems(design, tags("R1", "R01")))
        .containsExactly("Tag R01 on Example#test() names no requirement of design section 1.1");
  }

  @Test
  void aPhaseWithAnUnknownStateFails() {
    String design = design(List.of("R1"), List.of(phase("R1", "deliverd")), List.of());

    assertThat(problems(design, tags("R1")))
        .containsExactly("Phase 1 has the state 'deliverd'; a phase is planned or delivered");
  }

  @Test
  void aRowWithAnUnknownNumberFails() {
    String design = design(List.of("R1"), List.of(phase("R1", "planned")), List.of("R9"));

    assertThat(problems(design, tags()))
        .containsExactly(
            "R9 has a row of evidence outside tests in design section 12,"
                + " but no requirement of design section 1.1");
  }

  @Test
  void aNumberWithBothATestAndARowFails() {
    String design = design(List.of("R1"), List.of(phase("R1", "delivered")), List.of("R1"));

    assertThat(problems(design, tags("R1")))
        .containsExactly(
            "R1 has both a tagged test and a row of evidence outside tests in design section 12;"
                + " the row goes once a test exists");
  }

  @Test
  void aDocumentWithoutRequirementRowsFails() {
    String design = design(List.of(), List.of(phase("—", "delivered")), List.of());

    assertThat(problems(design, tags()))
        .containsExactly("No requirement row found in design section 1.1");
  }

  @Test
  void aDocumentWithoutPhaseRowsFails() {
    String design = design(List.of("R1"), List.of(), List.of());

    assertThat(problems(design, tags()))
        .containsExactly("No phase row found in design section 11.2");
  }

  private static List<String> problems(String design, Map<String, List<String>> testsByTag) {
    List<String> lines = design.lines().toList();
    SortedSet<String> requirements = requirementRows(section(lines, "### 1.1 "));
    List<String> phaseRows =
        section(lines, "### 11.2 ").stream().filter(PHASE_ROW.asPredicate()).toList();
    SortedSet<String> rowsOutsideTests = requirementRows(section(lines, "## 12. "));

    List<String> problems = new ArrayList<>();
    if (requirements.isEmpty()) {
      problems.add("No requirement row found in design section 1.1");
    }
    if (phaseRows.isEmpty()) {
      problems.add("No phase row found in design section 11.2");
    }
    if (!problems.isEmpty()) {
      return problems;
    }

    SortedSet<String> phased = new TreeSet<>(BY_NUMBER);
    SortedSet<String> delivered = new TreeSet<>(BY_NUMBER);
    for (String row : phaseRows) {
      List<String> cells = cells(row);
      String state = cells.get(cells.size() - 1);
      if (!STATES.contains(state)) {
        problems.add(
            "Phase "
                + cells.get(0)
                + " has the state '"
                + state
                + "'; a phase is planned or delivered");
        continue;
      }
      Set<String> listed = requirementsIn(cells.get(cells.size() - 2));
      phased.addAll(listed);
      if (state.equals("delivered")) {
        delivered.addAll(listed);
      }
    }

    for (String requirement : requirements) {
      boolean required = delivered.contains(requirement) || !phased.contains(requirement);
      boolean tested = testsByTag.containsKey(requirement);
      boolean rowed = rowsOutsideTests.contains(requirement);
      if (required && !tested && !rowed) {
        problems.add(missingEvidence(requirement));
      }
      if (tested && rowed) {
        problems.add(
            requirement
                + " has both a tagged test and a row of evidence outside tests in design section 12;"
                + " the row goes once a test exists");
      }
    }
    testsByTag.forEach((tag, tests) -> {
      if (!requirements.contains(tag)) {
        problems.add(
            "Tag "
                + tag
                + " on "
                + String.join(", ", tests)
                + " names no requirement of design section 1.1");
      }
    });
    for (String row : rowsOutsideTests) {
      if (!requirements.contains(row)) {
        problems.add(
            row
                + " has a row of evidence outside tests in design section 12,"
                + " but no requirement of design section 1.1");
      }
    }
    return problems;
  }

  /**
   * The requirement tags of every test and container under the root package, as -Dgroups sees them.
   */
  private static Map<String, List<String>> discoverRequirementTags() {
    TestPlan plan =
        LauncherFactory.create()
            .discover(
                LauncherDiscoveryRequestBuilder.request().selectors(selectPackage(ROOT)).build());
    SortedMap<String, List<String>> testsByTag = new TreeMap<>(BY_NUMBER);
    for (TestIdentifier root : plan.getRoots()) {
      for (TestIdentifier identifier : plan.getDescendants(root)) {
        for (TestTag tag : identifier.getTags()) {
          if (REQUIREMENT_TAG.matcher(tag.getName()).matches()) {
            testsByTag
                .computeIfAbsent(tag.getName(), unused -> new ArrayList<>())
                .add(describe(identifier));
          }
        }
      }
    }
    return testsByTag;
  }

  private static String describe(TestIdentifier identifier) {
    TestSource source = identifier.getSource().orElse(null);
    if (source instanceof MethodSource method) {
      return method.getClassName() + "#" + method.getMethodName();
    }
    if (source instanceof ClassSource type) {
      return type.getClassName();
    }
    return identifier.getUniqueId();
  }

  /** The lines from the heading that starts with the prefix up to the next heading. */
  private static List<String> section(List<String> lines, String headingPrefix) {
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

  private static SortedSet<String> requirementRows(List<String> section) {
    SortedSet<String> numbers = new TreeSet<>(BY_NUMBER);
    for (String line : section) {
      Matcher row = REQUIREMENT_ROW.matcher(line);
      if (row.find()) {
        numbers.add(row.group(1));
      }
    }
    return numbers;
  }

  private static List<String> cells(String row) {
    return Arrays.stream(CELL_SEPARATOR.split(row)).skip(1).map(String::strip).toList();
  }

  private static Set<String> requirementsIn(String cell) {
    return REQUIREMENT.matcher(cell).results().map(MatchResult::group).collect(Collectors.toSet());
  }

  private static String missingEvidence(String requirement) {
    return requirement
        + " has neither a tagged test nor a row of evidence outside tests in design section 12";
  }

  private static String phase(String requirements, String state) {
    return "| 1 | `feature/example` | Something | " + requirements + " | " + state + " |";
  }

  private static Map<String, List<String>> tags(String... tags) {
    return Arrays.stream(tags)
        .collect(Collectors.toMap(tag -> tag, tag -> List.of("Example#test()")));
  }

  private static String design(
      List<String> requirements, List<String> phases, List<String> rowsOutsideTests) {
    return String.join(
        "\n",
        "## 1. Goal",
        "### 1.1 Requirements",
        "| # | Requirement |",
        "|---|---|",
        requirements.stream()
            .map(number -> "| " + number + " | Something |")
            .collect(Collectors.joining("\n")),
        "### 1.2 Next",
        "## 11. Delivery phases",
        "### 11.2 Phases",
        "| # | Branch | Delivers | Requirements | State |",
        "|---|---|---|---|---|",
        String.join("\n", phases),
        "### 11.3 Next",
        "## 12. Requirements traceability",
        "| Requirement | Evidence |",
        "|---|---|",
        rowsOutsideTests.stream()
            .map(number -> "| " + number + " | Something |")
            .collect(Collectors.joining("\n")),
        "## 13. Next");
  }
}
